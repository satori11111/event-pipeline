from event_processor.offset_tracker import OffsetTracker


def test_in_order_completion_advances_frontier():
    tracker = OffsetTracker()
    for off in (10, 11, 12):
        tracker.received("events", 0, off)
    for off in (10, 11, 12):
        tracker.completed("events", 0, off)

    snap = tracker.snapshot_committable()
    assert len(snap) == 1
    assert (snap[0].topic, snap[0].partition, snap[0].offset) == ("events", 0, 13)


def test_out_of_order_completion_holds_frontier():
    tracker = OffsetTracker()
    for off in (10, 11, 12):
        tracker.received("events", 0, off)

    # 11 and 12 finish first; 10 still in flight
    tracker.completed("events", 0, 12)
    tracker.completed("events", 0, 11)

    snap = tracker.snapshot_committable()
    assert snap[0].offset == 10  # frontier has not advanced

    # 10 finishes — frontier jumps to 13 (one past the highest contiguous)
    tracker.completed("events", 0, 10)
    snap = tracker.snapshot_committable()
    assert snap[0].offset == 13


def test_independent_partitions_advance_independently():
    tracker = OffsetTracker()
    tracker.received("events", 0, 10)
    tracker.received("events", 1, 20)
    tracker.completed("events", 0, 10)

    snap = {(o.topic, o.partition): o.offset for o in tracker.snapshot_committable()}
    assert snap[("events", 0)] == 11
    assert snap[("events", 1)] == 20  # nothing completed yet on partition 1


def test_revoked_partition_state_is_dropped():
    tracker = OffsetTracker()
    tracker.received("events", 0, 5)
    tracker.completed("events", 0, 5)

    tracker.reset_partitions([("events", 0)])
    assert tracker.snapshot_committable() == []
