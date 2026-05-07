"""Per-partition contiguous-completion tracker.

Workers may finish out of order; we only commit the highest *contiguous* completed
offset per partition so a crash never advances past an unfinished message."""
from __future__ import annotations

import threading
from dataclasses import dataclass, field
from typing import Iterable


@dataclass
class _PartitionState:
    next_expected: int | None = None  # contiguous frontier; everything below is done
    completed: set[int] = field(default_factory=set)


@dataclass(frozen=True)
class CommittableOffset:
    """Kafka commit offset = "next message to read" = our `next_expected`."""
    topic: str
    partition: int
    offset: int


class OffsetTracker:
    """Thread-safe. `received` runs on the consumer thread (in order); `completed` from any worker."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._partitions: dict[tuple[str, int], _PartitionState] = {}

    def received(self, topic: str, partition: int, offset: int) -> None:
        key = (topic, partition)
        with self._lock:
            state = self._partitions.get(key)
            if state is None:
                state = _PartitionState(next_expected=offset)
                self._partitions[key] = state
            elif state.next_expected is None:
                state.next_expected = offset

    def completed(self, topic: str, partition: int, offset: int) -> None:
        key = (topic, partition)
        with self._lock:
            state = self._partitions.get(key)
            if state is None or state.next_expected is None:
                # Defensive: completion before received() — shouldn't happen with single-threaded poll.
                state = state or _PartitionState()
                state.completed.add(offset)
                self._partitions[key] = state
                return
            state.completed.add(offset)
            while state.next_expected in state.completed:
                state.completed.discard(state.next_expected)
                state.next_expected += 1

    def snapshot_committable(self) -> list[CommittableOffset]:
        out: list[CommittableOffset] = []
        with self._lock:
            for (topic, partition), state in self._partitions.items():
                if state.next_expected is None:
                    continue
                out.append(CommittableOffset(topic, partition, state.next_expected))
        return out

    def reset_partitions(self, partitions: Iterable[tuple[str, int]]) -> None:
        """Drop state for revoked partitions after their workers have drained."""
        with self._lock:
            for key in partitions:
                self._partitions.pop(key, None)
