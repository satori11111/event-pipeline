import threading
import time

import pytest

from event_processor.worker import PartitionWorker, WorkItem


class _BlockingProcessor:
    def __init__(self):
        self.gate = threading.Event()
        self.processed: list[int] = []

    def process(self, raw_value: bytes) -> str:
        self.gate.wait(timeout=5.0)
        self.processed.append(int(raw_value))
        return "ok"


class _OrderedProcessor:
    def __init__(self):
        self.processed: list[int] = []

    def process(self, raw_value: bytes) -> str:
        self.processed.append(int(raw_value))
        return "ok"


def _item(offset: int) -> WorkItem:
    return WorkItem(topic="events", partition=0, offset=offset, key=None,
                    value=str(offset).encode())


def test_processes_in_submission_order():
    proc = _OrderedProcessor()
    completions: list[int] = []
    worker = PartitionWorker(0, queue_size=10, processor=proc,
                             on_complete=lambda i, e: completions.append(i.offset))
    worker.start()

    for off in range(5):
        worker.submit(_item(off))
    worker.stop()
    worker.join(timeout=2.0)

    assert proc.processed == [0, 1, 2, 3, 4]
    assert completions == [0, 1, 2, 3, 4]


def test_bounded_queue_applies_backpressure():
    proc = _BlockingProcessor()
    worker = PartitionWorker(0, queue_size=2, processor=proc,
                             on_complete=lambda i, e: None)
    worker.start()
    try:
        # First two fit (queue_size=2). The first is also pulled into
        # the worker thread immediately and blocks on `gate`, so a third
        # submit must block — that's the backpressure we want.
        worker.submit(_item(0))
        worker.submit(_item(1))
        worker.submit(_item(2))

        blocked = threading.Event()

        def _try_submit():
            worker.submit(_item(3))
            blocked.set()

        t = threading.Thread(target=_try_submit, daemon=True)
        t.start()
        # Without releasing the gate, the fourth submit cannot complete.
        assert not blocked.wait(timeout=0.3)

        proc.gate.set()
        assert blocked.wait(timeout=2.0), "expected submit to unblock once queue drains"
    finally:
        proc.gate.set()
        worker.stop()
        worker.join(timeout=2.0)


def test_processor_failure_still_completes_item():
    class _Boom:
        def process(self, raw_value: bytes) -> str:
            raise RuntimeError("boom")

    completions: list[tuple[int, BaseException | None]] = []
    worker = PartitionWorker(0, queue_size=4, processor=_Boom(),
                             on_complete=lambda i, e: completions.append((i.offset, e)))
    worker.start()
    worker.submit(_item(7))
    worker.stop()
    worker.join(timeout=2.0)

    assert len(completions) == 1
    offset, err = completions[0]
    assert offset == 7
    assert isinstance(err, RuntimeError)
