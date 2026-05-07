"""Kafka consumer: single-threaded poll/commit, one worker per partition,
bounded queues for backpressure, contiguous-only offset commits, drain on SIGTERM/SIGINT."""
from __future__ import annotations

import logging
import threading
import time
from typing import Iterable

from confluent_kafka import Consumer, KafkaError, KafkaException, TopicPartition

from .config import Config
from .offset_tracker import OffsetTracker
from .worker import PartitionWorker, WorkItem


log = logging.getLogger(__name__)


class ConsumerService:
    def __init__(self, config: Config, processor) -> None:
        self._config = config
        self._processor = processor
        self._tracker = OffsetTracker()
        self._workers: dict[int, PartitionWorker] = {}
        self._stop_event = threading.Event()
        self._fatal: BaseException | None = None
        # Skip no-op commits by remembering the last committed offset per partition.
        self._last_committed: dict[tuple[str, int], int] = {}

        self._consumer = Consumer({
            "bootstrap.servers": config.kafka_bootstrap,
            "group.id": config.kafka_group_id,
            "enable.auto.commit": False,
            "auto.offset.reset": "earliest",
            # Drops only the affected partitions on rebalance; unrelated workers keep running.
            "partition.assignment.strategy": "cooperative-sticky",
        })

    def request_stop(self) -> None:
        log.info("Stop requested")
        self._stop_event.set()

    def run(self) -> int:
        self._consumer.subscribe(
            [self._config.kafka_topic],
            on_assign=self._on_assign,
            on_revoke=self._on_revoke,
        )
        next_commit_at = time.monotonic() + self._config.commit_interval_seconds
        try:
            while not self._stop_event.is_set():
                msg = self._consumer.poll(timeout=self._config.poll_timeout_seconds)
                if msg is not None:
                    if msg.error() is not None:
                        if msg.error().code() == KafkaError._PARTITION_EOF:
                            continue
                        raise KafkaException(msg.error())
                    self._dispatch(msg)

                if time.monotonic() >= next_commit_at:
                    self._commit_progress()
                    next_commit_at = time.monotonic() + self._config.commit_interval_seconds
        except BaseException as exc:  # noqa: BLE001
            self._fatal = exc
            log.exception("Fatal consumer error")
        finally:
            self._drain_and_close()

        return 0 if self._fatal is None else 1

    def _dispatch(self, msg) -> None:
        item = WorkItem(
            topic=msg.topic(),
            partition=msg.partition(),
            offset=msg.offset(),
            key=msg.key(),
            value=msg.value(),
        )
        self._tracker.received(item.topic, item.partition, item.offset)
        worker = self._workers.get(item.partition)
        if worker is None:
            log.error("No worker for partition %d, message dropped", item.partition)
            self._tracker.completed(item.topic, item.partition, item.offset)
            return
        worker.submit(item)  # blocks under backpressure

    def _on_complete(self, item: WorkItem, err: BaseException | None) -> None:
        # Always advance frontier — a poison message must not stall the partition.
        self._tracker.completed(item.topic, item.partition, item.offset)

    def _on_assign(self, consumer: Consumer, partitions: list[TopicPartition]) -> None:
        log.info("Partitions assigned: %s", [tp.partition for tp in partitions])
        for tp in partitions:
            if tp.partition not in self._workers:
                worker = PartitionWorker(
                    partition=tp.partition,
                    queue_size=self._config.worker_queue_size,
                    processor=self._processor,
                    on_complete=self._on_complete,
                )
                worker.start()
                self._workers[tp.partition] = worker
        consumer.incremental_assign(partitions)

    def _on_revoke(self, consumer: Consumer, partitions: list[TopicPartition]) -> None:
        log.info("Partitions revoked: %s", [tp.partition for tp in partitions])
        # Drain workers first so committed offsets reflect actually-processed messages.
        for tp in partitions:
            worker = self._workers.pop(tp.partition, None)
            if worker is None:
                continue
            worker.stop()
            worker.join(timeout=self._config.shutdown_timeout_seconds)
        self._commit_progress()
        revoked_keys = [(tp.topic, tp.partition) for tp in partitions]
        for key in revoked_keys:
            self._last_committed.pop(key, None)
        self._tracker.reset_partitions(revoked_keys)
        consumer.incremental_unassign(partitions)

    def _commit_progress(self) -> None:
        new_offsets: list[TopicPartition] = []
        snapshot = self._tracker.snapshot_committable()
        for o in snapshot:
            key = (o.topic, o.partition)
            if self._last_committed.get(key) != o.offset:
                new_offsets.append(TopicPartition(o.topic, o.partition, o.offset))
        if not new_offsets:
            return
        try:
            self._consumer.commit(offsets=new_offsets, asynchronous=False)
            for tp in new_offsets:
                self._last_committed[(tp.topic, tp.partition)] = tp.offset
            log.debug("Committed %s", new_offsets)
        except KafkaException as exc:
            # Retried at the next interval; a higher offset later subsumes this miss.
            log.warning("Commit failed: %s", exc)

    def _drain_and_close(self) -> None:
        log.info("Draining %d worker(s)", len(self._workers))
        for w in self._workers.values():
            w.stop()
        deadline = time.monotonic() + self._config.shutdown_timeout_seconds
        for w in self._workers.values():
            remaining = max(0.0, deadline - time.monotonic())
            w.join(timeout=remaining)
            if w.is_alive():
                log.warning("Worker did not exit within shutdown timeout")
        self._commit_progress()
        try:
            self._consumer.close()
        except Exception:  # noqa: BLE001
            log.exception("Error closing consumer")
