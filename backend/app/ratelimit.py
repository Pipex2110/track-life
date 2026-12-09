"""Limitador de intentos en memoria (ventana deslizante) para endpoints de autenticación.

Es por proceso: con varias réplicas de la API cada una lleva su propia cuenta.
Detrás de un proxy inverso, ejecutar uvicorn con --proxy-headers para que
request.client.host sea la IP real del cliente.
"""
from collections import defaultdict, deque
from threading import Lock
from time import monotonic

from fastapi import HTTPException, Request

from .config import settings


class RateLimiter:
    def __init__(self):
        self._hits: dict[str, deque] = defaultdict(deque)
        self._lock = Lock()

    def allow(self, key: str, limit: int, window_seconds: float = 60.0) -> bool:
        now = monotonic()
        with self._lock:
            hits = self._hits[key]
            while hits and now - hits[0] >= window_seconds:
                hits.popleft()
            if len(hits) >= limit:
                return False
            hits.append(now)
            if len(self._hits) > 10_000:  # poda básica de claves inactivas
                for k in [k for k, v in self._hits.items() if not v or now - v[-1] >= window_seconds]:
                    self._hits.pop(k, None)
            return True

    def reset(self):
        with self._lock:
            self._hits.clear()


limiter = RateLimiter()


def enforce_sos_rate_limit(user_id: int) -> None:
    """Limit SOS creation per account across direct and offline-sync ingestion."""
    if not settings.rate_limit_enabled:
        return
    if not limiter.allow(f"sos:user:{user_id}", settings.sos_rate_limit_per_minute):
        raise HTTPException(
            429,
            "Demasiadas alertas SOS; espera un minuto antes de volver a intentarlo",
            headers={"Retry-After": "60"},
        )


def auth_rate_limit(request: Request):
    if not settings.rate_limit_enabled:
        return
    ip = request.client.host if request.client else "desconocido"
    if not limiter.allow(f"auth:{ip}", settings.auth_rate_limit_per_minute):
        raise HTTPException(429, "Demasiados intentos; espera un minuto", headers={"Retry-After": "60"})
