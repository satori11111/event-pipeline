"""JSON → XML → Minio. Idempotent uploads via deterministic object key."""
from __future__ import annotations

import json
import logging
from io import BytesIO
from typing import Any, Protocol

import xmltodict


log = logging.getLogger(__name__)


class _MinioLike(Protocol):
    def put_object(self, bucket: str, name: str, data: Any, length: int) -> Any: ...


class XmlMinioProcessor:
    """JSON envelope → XML → Minio. Object key `{event_id}.xml` makes uploads idempotent."""

    def __init__(self, minio_client: _MinioLike, bucket: str) -> None:
        self._minio = minio_client
        self._bucket = bucket

    def process(self, raw_value: bytes) -> str:
        envelope = json.loads(raw_value.decode("utf-8"))
        event_id = envelope.get("id")
        if not event_id:
            raise ValueError("Message envelope missing 'id'")
        payload = envelope.get("payload", envelope)

        xml = xmltodict.unparse({"event": payload}, pretty=True)
        body = xml.encode("utf-8")

        object_key = f"{event_id}.xml"
        self._minio.put_object(self._bucket, object_key, BytesIO(body), length=len(body))
        log.info("Stored %s (%d bytes)", object_key, len(body))
        return object_key
