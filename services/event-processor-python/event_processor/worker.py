"""Per-partition worker. Serial execution preserves per-key ordering (Kafka same-key →
same-partition); the bounded queue blocks the consumer's submit when full → backpressure."""
from __future__ import annotations

import logging
import queue
import threading
from dataclasses import dataclass
from typing import Callable, Protocol


log = logging.getLogger(__name__)


@dataclass
class WorkItem:
    topic: str
    partition: int
    offset: int
    key: bytes | None
    value: bytes


class _Stop:
    pass


_STOP = _Stop()


class _ProcessorLike(Protocol):
    def process(self, raw_value: bytes) -> str: ...


class PartitionWorker:
    """Single-threaded queue executor for one Kafka partition."""

    def __init__(
        self,
        partition: int,
        queue_size: int,
        processor: _ProcessorLike,
        on_complete: Callable[[WorkItem, BaseException | None], None],
    ) -> None:
        self._partition = partition
        self._queue: queue.Queue = queue.Queue(maxsize=queue_size)
        self._processor = processor
        self._on_complete = on_complete
        self._thread = threading.Thread(
            target=self._run,
            daemon=False,
            name=f"event-worker-p{partition}",
        )

    def start(self) -> None:
        self._thread.start()

    def submit(self, item: WorkItem) -> None:
        """Blocks if the worker queue is full — the backpressure mechanism."""
        self._queue.put(item)

    def stop(self) -> None:
        self._queue.put(_STOP)

    def join(self, timeout: float | None = None) -> None:
        self._thread.join(timeout)

    def is_alive(self) -> bool:
        return self._thread.is_alive()

    def _run(self) -> None:
        log.info("Worker for partition %d started", self._partition)
        while True:
            item = self._queue.get()
            if isinstance(item, _Stop):
                log.info("Worker for partition %d stopping", self._partition)
                return

            err: BaseException | None = None
            try:
                self._processor.process(item.value)
            except BaseException as exc:  # noqa: BLE001  — we re-raise via callback
                err = exc
                log.exception(
                    "Failed to process partition=%d offset=%d",
                    item.partition, item.offset,
                )
            finally:
                self._on_complete(item, err)
