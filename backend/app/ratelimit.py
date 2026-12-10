"""Limitador de intentos en memoria (ventana deslizante) para endpoints de autenticación.

Es por proceso: con varias réplicas de la API cada una lleva su propia cuenta.
Detrás de un proxy inverso, Uvicorn solo debe confiar en las IP/CIDR declaradas
en TRUSTED_PROXY_IPS; no se debe confiar en cabeceras de cualquier origen.
"""
from collections import deque
from threading import Lock
from time import monotonic

from fastapi import HTTPException, Request

from .config import settings


class RateLimiter:
    """Ventanas deslizantes con un máximo estricto de claves en memoria.

    Si se alcanza max_keys y no hay claves vencidas que liberar, las claves
    nuevas se rechazan temporalmente (fail closed). Las claves ya registradas
    siguen aplicando su propio límite. Esto evita crecimiento ilimitado a costa
    de una posible degradación temporal ante cardinalidad extrema de IPs.
    """

    def __init__(self, max_keys: int = 10_000):
        if max_keys < 1:
            raise ValueError("max_keys debe ser al menos 1")
        self.max_keys = max_keys
        self._hits: dict[str, deque] = {}
        self._lock = Lock()

    @staticmethod
    def _prune(hits: deque, now: float, window_seconds: float) -> None:
        while hits and now - hits[0] >= window_seconds:
            hits.popleft()

    def _prune_expired_keys(self, now: float, window_seconds: float) -> None:
        expired = []
        for key, hits in self._hits.items():
            self._prune(hits, now, window_seconds)
            if not hits:
                expired.append(key)
        for key in expired:
            self._hits.pop(key, None)

    def allow(self, key: str, limit: int, window_seconds: float = 60.0) -> bool:
        now = monotonic()
        with self._lock:
            hits = self._hits.get(key)
            if hits is None:
                if len(self._hits) >= self.max_keys:
                    self._prune_expired_keys(now, window_seconds)
                if len(self._hits) >= self.max_keys:
                    return False
                hits = deque()
                self._hits[key] = hits
            else:
                self._prune(hits, now, window_seconds)

            if len(hits) >= limit:
                return False
            hits.append(now)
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


def allow_websocket_handshake(client_ip: str) -> bool:
    """Bound unauthenticated WebSocket handshakes before touching the database."""
    if not settings.rate_limit_enabled:
        return True
    return limiter.allow(f"websocket:{client_ip}", limit=30, window_seconds=60.0)
