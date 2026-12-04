"""Limpieza periódica de datos vencidos. Se ejecuta al arrancar y luego cada N minutos."""
from datetime import datetime, timedelta, timezone

from sqlalchemy import delete
from sqlalchemy.orm import Session

from . import models
from .config import settings


def purge_expired(db: Session, now: datetime | None = None) -> dict[str, int]:
    now = now or datetime.now(timezone.utc)
    counts: dict[str, int] = {}

    # Tickets WebSocket: vigencia de 60 s; se conservan 1 día solo para diagnóstico.
    counts["socket_tickets"] = db.execute(
        delete(models.SocketTicket).where(models.SocketTicket.expires_at < now - timedelta(days=1))
    ).rowcount or 0

    # Invitaciones vencidas hace más de 30 días.
    counts["invites"] = db.execute(
        delete(models.Invite).where(models.Invite.expires_at < now - timedelta(days=30))
    ).rowcount or 0

    # Sesiones de renovación vencidas o revocadas hace más de 30 días.
    cutoff = now - timedelta(days=30)
    expired = db.execute(
        delete(models.RefreshSession).where(models.RefreshSession.expires_at < cutoff)
    ).rowcount or 0
    revoked = db.execute(
        delete(models.RefreshSession).where(models.RefreshSession.revoked_at.is_not(None),
                                            models.RefreshSession.revoked_at < cutoff)
    ).rowcount or 0
    counts["refresh_sessions"] = expired + revoked

    if settings.location_retention_days > 0:
        counts["locations"] = db.execute(
            delete(models.Location).where(
                models.Location.recorded_at < now - timedelta(days=settings.location_retention_days))
        ).rowcount or 0

    if settings.sync_operation_retention_days > 0:
        counts["sync_operations"] = db.execute(
            delete(models.SyncOperation).where(
                models.SyncOperation.created_at < now - timedelta(days=settings.sync_operation_retention_days))
        ).rowcount or 0

    db.commit()
    return counts
