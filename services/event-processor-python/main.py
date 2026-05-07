"""event-processor entrypoint. See `event_processor/consumer.py` for the concurrency model."""
from __future__ import annotations

import logging
import signal
import sys

from minio import Minio

from event_processor.config import Config
from event_processor.consumer import ConsumerService
from event_processor.processor import XmlMinioProcessor


log = logging.getLogger("event-processor")


def _setup_logging() -> None:
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)-5s %(threadName)s %(name)s - %(message)s",
        stream=sys.stdout,
    )


def _ensure_bucket(client: Minio, bucket: str) -> None:
    if not client.bucket_exists(bucket):
        client.make_bucket(bucket)
        log.info("Created bucket %r", bucket)


def main() -> int:
    _setup_logging()
    config = Config.from_env()

    minio_client = Minio(
        config.minio_endpoint,
        access_key=config.minio_access_key,
        secret_key=config.minio_secret_key,
        secure=config.minio_secure,
    )
    _ensure_bucket(minio_client, config.minio_bucket)

    processor = XmlMinioProcessor(minio_client, config.minio_bucket)
    service = ConsumerService(config, processor)

    def _on_signal(signum, _frame):
        log.info("Received signal %s — initiating graceful shutdown", signum)
        service.request_stop()

    signal.signal(signal.SIGTERM, _on_signal)
    signal.signal(signal.SIGINT, _on_signal)

    return service.run()


if __name__ == "__main__":
    sys.exit(main())
