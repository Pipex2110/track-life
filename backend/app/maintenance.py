"""Limpieza periódica de datos vencidos. Se ejecuta al arrancar y luego cada N minutos."""
from datetime import datetime, timedelta, timezone

from sqlalchemy import delete, exists, or_, select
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

    # Los puntos GPS de rutas tienen timestamp epoch en milisegundos.
    # La política de ubicación también gobierna la retención de rutas detalladas.
    if settings.location_retention_days > 0:
        route_cutoff_ms = int((now - timedelta(days=settings.location_retention_days)).timestamp() * 1000)
        # Purge by point timestamp AND by parent trip age. A route belonging to
        # an expired trip must not survive merely because a malformed/late point
        # carries a newer timestamp. Correlation includes user_id because
        # client_trip_id is scoped to the owner, not globally unique.
        expired_parent_trip = exists(
            select(1).select_from(models.TripSummary).where(
                models.TripSummary.user_id == models.TripRoutePoint.user_id,
                models.TripSummary.client_trip_id == models.TripRoutePoint.client_trip_id,
                models.TripSummary.start_time_ms < route_cutoff_ms,
            ).correlate(models.TripRoutePoint)
        )
        counts["trip_route_points"] = db.execute(
            delete(models.TripRoutePoint).where(or_(
                models.TripRoutePoint.recorded_at_ms < route_cutoff_ms,
                expired_parent_trip,
            ))
        ).rowcount or 0

        # Mantener métricas del viaje, eliminando únicamente coordenadas precisas.
        trip_cutoff_ms = route_cutoff_ms
        stale_trips = db.query(models.TripSummary).filter(
            models.TripSummary.start_time_ms < trip_cutoff_ms
        ).update({
            models.TripSummary.start_latitude: None,
            models.TripSummary.start_longitude: None,
            models.TripSummary.end_latitude: None,
            models.TripSummary.end_longitude: None,
        }, synchronize_session=False)
        counts["trip_coordinates_sanitized"] = stale_trips

    if settings.sync_operation_retention_days > 0:
        counts["sync_operations"] = db.execute(
            delete(models.SyncOperation).where(
                models.SyncOperation.created_at < now - timedelta(days=settings.sync_operation_retention_days))
        ).rowcount or 0

    db.commit()
    return counts
