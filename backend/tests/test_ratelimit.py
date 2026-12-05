from fastapi import HTTPException
from fastapi.testclient import TestClient

from app.config import settings
from app.ratelimit import limiter


def test_rate_limiter_blocks_after_limit():
    limiter.reset()
    assert limiter.allow("test-key", 2, window_seconds=60)
    assert limiter.allow("test-key", 2, window_seconds=60)
    assert not limiter.allow("test-key", 2, window_seconds=60)
    limiter.reset()
