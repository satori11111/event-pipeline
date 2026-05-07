"""Environment-driven configuration for the processor."""
from __future__ import annotations

import os
from dataclasses import dataclass


def _env(name: str, default: str | None = None) -> str:
    value = os.environ.get(name, default)
    if value is None:
        raise RuntimeError(f"Required environment variable {name} is not set")
    return value


def _env_int(name: str, default: int) -> int:
    raw = os.environ.get(name)
    return int(raw) if raw is not None else default


def _env_float(name: str, default: float) -> float:
    raw = os.environ.get(name)
    return float(raw) if raw is not None else default


def _env_bool(name: str, default: bool) -> bool:
    raw = os.environ.get(name)
    if raw is None:
        return default
    return raw.strip().lower() in {"1", "true", "yes", "on"}


@dataclass(frozen=True)
class Config:
    """Env-driven config."""

    kafka_bootstrap: str
    kafka_topic: str
    kafka_group_id: str

    minio_endpoint: str
    minio_access_key: str
    minio_secret_key: str
    minio_secure: bool
    minio_bucket: str

    worker_queue_size: int  # consumer blocks on submit when full → backpressure
    poll_timeout_seconds: float
    commit_interval_seconds: float  # only contiguous-completed offsets are committed
    shutdown_timeout_seconds: float  # SIGTERM drain budget

    @classmethod
    def from_env(cls) -> "Config":
        return cls(
            kafka_bootstrap=_env("KAFKA_BOOTSTRAP", "localhost:9092"),
            kafka_topic=_env("KAFKA_TOPIC", "events"),
            kafka_group_id=_env("KAFKA_GROUP_ID", "event-processor-group"),
            minio_endpoint=_env("MINIO_ENDPOINT", "localhost:9000"),
            minio_access_key=_env("MINIO_ACCESS_KEY", "minioadmin"),
            minio_secret_key=_env("MINIO_SECRET_KEY", "minioadmin"),
            minio_secure=_env_bool("MINIO_SECURE", False),
            minio_bucket=_env("MINIO_BUCKET", "events"),
            worker_queue_size=_env_int("WORKER_QUEUE_SIZE", 64),
            poll_timeout_seconds=_env_float("POLL_TIMEOUT_SECONDS", 1.0),
            commit_interval_seconds=_env_float("COMMIT_INTERVAL_SECONDS", 5.0),
            shutdown_timeout_seconds=_env_float("SHUTDOWN_TIMEOUT_SECONDS", 30.0),
        )
