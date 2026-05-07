import json
from io import BytesIO

import pytest
import xmltodict

from event_processor.processor import XmlMinioProcessor


class FakeMinio:
    def __init__(self):
        self.uploads: list[tuple[str, str, bytes]] = []

    def put_object(self, bucket, name, data, length):
        body = data.read() if hasattr(data, "read") else bytes(data)
        assert len(body) == length
        self.uploads.append((bucket, name, body))


def test_object_key_is_deterministic_event_id():
    fake = FakeMinio()
    processor = XmlMinioProcessor(fake, "events")
    envelope = {"id": "abc-123", "payload": {"type": "click", "value": 1}}

    object_key = processor.process(json.dumps(envelope).encode("utf-8"))

    assert object_key == "abc-123.xml"
    assert len(fake.uploads) == 1
    bucket, name, body = fake.uploads[0]
    assert bucket == "events"
    assert name == "abc-123.xml"
    parsed = xmltodict.parse(body)
    assert parsed["event"]["type"] == "click"
    assert parsed["event"]["value"] == "1"


def test_replay_overwrites_same_object_key():
    fake = FakeMinio()
    processor = XmlMinioProcessor(fake, "events")
    envelope = {"id": "abc-123", "payload": {"type": "x"}}

    processor.process(json.dumps(envelope).encode("utf-8"))
    processor.process(json.dumps(envelope).encode("utf-8"))

    # Two uploads, both targeting the same object key — Minio overwrites,
    # so there's a single logical object at the end. No duplicates.
    assert [name for (_, name, _) in fake.uploads] == ["abc-123.xml", "abc-123.xml"]


def test_missing_id_is_rejected():
    processor = XmlMinioProcessor(FakeMinio(), "events")
    with pytest.raises(ValueError):
        processor.process(b'{"payload": {"type": "x"}}')
