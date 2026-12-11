from datetime import datetime, timedelta, timezone
import json
from typing import ClassVar
from pydantic import BaseModel, EmailStr, Field, model_validator

# 2100-01-01 en milisegundos desde epoch; evita valores absurdos.
MAX_EPOCH_MS = 4_102_444_800_000

class RegisterIn(BaseModel):
    email: EmailStr
    display_name: str = Field(min_length=2, max_length=80)
    password: str = Field(min_length=10, max_length=128)
class LoginIn(BaseModel): email: EmailStr; password: str
class GoogleSignInIn(BaseModel): id_token: str = Field(min_length=100, max_length=8192)
class TokenOut(BaseModel): access_token: str; refresh_token: str; token_type: str = "bearer"; expires_in: int
class CircleIn(BaseModel): name: str = Field(min_length=2, max_length=80)
class LocationIn(BaseModel):
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    accuracy_m: float | None = Field(default=None, ge=0, le=10000)
    speed_kmh: float | None = Field(default=None, ge=0, le=400)
    activity: str = Field(default="A pie", pattern="^(A pie|En vehículo)$")
    battery_pct: int | None = Field(default=None, ge=0, le=100)
    recorded_at: datetime | None = None

    @model_validator(mode="after")
    def reject_implausible_future_timestamp(self):
        if self.recorded_at is not None:
            recorded_at = self.recorded_at
            if recorded_at.tzinfo is None:
                recorded_at = recorded_at.replace(tzinfo=timezone.utc)
            else:
                recorded_at = recorded_at.astimezone(timezone.utc)
            if recorded_at > datetime.now(timezone.utc) + timedelta(minutes=5):
                raise ValueError("La fecha GPS no puede estar más de 5 minutos en el futuro")
        return self
class SosIn(BaseModel):
    circle_id: int | None = Field(default=None, ge=1)
    latitude: float | None = Field(default=None, ge=-90, le=90)
    longitude: float | None = Field(default=None, ge=-180, le=180)
    message: str = Field(default="Necesito ayuda", min_length=1, max_length=500)

    @model_validator(mode="after")
    def validate_coordinate_pair(self):
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("latitude y longitude deben enviarse juntas")
        return self
class SyncIn(BaseModel):
    # Bound the aggregate payload, not only operation count: a small number of
    # oversized nested payloads must not monopolize memory or database work.
    MAX_PAYLOAD_BYTES: ClassVar[int] = 1_048_576

    operations: list[dict] = Field(max_length=500)

    @model_validator(mode="after")
    def validate_total_payload_size(self):
        try:
            payload_size = len(json.dumps(
                {"operations": self.operations},
                ensure_ascii=False,
                separators=(",", ":"),
            ).encode("utf-8"))
        except (TypeError, ValueError, UnicodeEncodeError) as exc:
            raise ValueError("El contenido de sincronización no es válido") from exc
        if payload_size > self.MAX_PAYLOAD_BYTES:
            raise ValueError("El lote de sincronización supera el límite de 1 MiB")
        return self


class RefreshIn(BaseModel):
    refresh_token: str
class JoinCircleIn(BaseModel):
    code: str = Field(min_length=8, max_length=64)
class SosResolveIn(BaseModel):
    status: str = Field(pattern="^(resolved|cancelled)$")
class SyncOperationIn(BaseModel):
    operation_id: str = Field(min_length=8, max_length=80)
    type: str = Field(pattern="^(location|trip_summary|route_points|sos)$")
    payload: dict

class SosSyncPayload(BaseModel):
    circle_id: int | None = Field(default=None, ge=1)
    latitude: float | None = Field(default=None, ge=-90, le=90)
    longitude: float | None = Field(default=None, ge=-180, le=180)
    message: str = Field(default="Necesito ayuda", min_length=1, max_length=500)

    @model_validator(mode="after")
    def validate_coordinate_pair(self):
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("latitude y longitude deben enviarse juntas")
        return self


class TripRoutePointPayload(BaseModel):
    point_id: str = Field(min_length=1, max_length=80)
    sequence: int = Field(ge=0, le=10_000_000)
    recorded_at_ms: int = Field(ge=0, le=MAX_EPOCH_MS)
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    accuracy_m: float | None = Field(default=None, ge=0, le=10000)
    speed_kmh: float | None = Field(default=None, ge=0, le=400)
    activity: str = Field(default="A pie", pattern="^(A pie|En vehículo)$")

class TripRouteBatchPayload(BaseModel):
    client_trip_id: str = Field(min_length=1, max_length=80)
    points: list[TripRoutePointPayload] = Field(min_length=1, max_length=500)


class PasswordConfirmIn(BaseModel):
    password: str = Field(min_length=1, max_length=128)


class ProfileUpdateIn(BaseModel):
    display_name: str = Field(min_length=2, max_length=80)
class PasswordChangeIn(BaseModel):
    current_password: str = Field(min_length=1, max_length=128)
    new_password: str = Field(min_length=10, max_length=128)


class TripSummaryPayload(BaseModel):
    client_trip_id: str = Field(min_length=1, max_length=80)
    start_time_ms: int = Field(ge=0, le=MAX_EPOCH_MS)
    end_time_ms: int | None = Field(default=None, ge=0, le=MAX_EPOCH_MS)
    distance_meters: float = Field(ge=0, le=10_000_000)
    duration_seconds: int = Field(ge=0, le=31_536_000)
    average_speed_kmh: float = Field(ge=0, le=400)
    max_speed_kmh: float = Field(ge=0, le=500)
    start_latitude: float | None = Field(default=None, ge=-90, le=90)
    start_longitude: float | None = Field(default=None, ge=-180, le=180)
    end_latitude: float | None = Field(default=None, ge=-90, le=90)
    end_longitude: float | None = Field(default=None, ge=-180, le=180)

    @model_validator(mode="after")
    def validate_trip_times_and_speeds(self):
        if self.end_time_ms is not None and self.end_time_ms < self.start_time_ms:
            raise ValueError("end_time_ms no puede ser anterior a start_time_ms")
        if self.max_speed_kmh < self.average_speed_kmh:
            raise ValueError("max_speed_kmh no puede ser menor que average_speed_kmh")
        return self


class EmailCodeRequest(BaseModel):
    email: EmailStr

class EmailCodeConfirm(BaseModel):
    email: EmailStr
    code: str = Field(min_length=6, max_length=6, pattern=r"^[0-9]{6}$")

class PasswordResetConfirm(BaseModel):
    email: EmailStr
    code: str = Field(min_length=6, max_length=6, pattern=r"^[0-9]{6}$")
    new_password: str = Field(min_length=10, max_length=128)

class DeviceTokenIn(BaseModel):
    token: str = Field(min_length=20, max_length=4096)
    platform: str = Field(default="android", pattern="^(android|ios)$")
