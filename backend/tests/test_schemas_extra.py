import pytest
from pydantic import ValidationError
from app.schemas import TripSummaryPayload, TripRoutePointPayload


def test_epoch_ms_above_year_2100_is_rejected():
    base = dict(client_trip_id="t", start_time_ms=1_764_700_000_000, distance_meters=1,
                duration_seconds=1, average_speed_kmh=1, max_speed_kmh=2)
    TripSummaryPayload(**base)  # ms actuales (> 2^31) son válidos
    with pytest.raises(ValidationError):
        TripSummaryPayload(**{**base, "start_time_ms": 10**15})


def test_route_point_sequence_and_time_limits():
    ok = dict(point_id="1", sequence=0, recorded_at_ms=1_764_700_000_000, latitude=1, longitude=1)
    TripRoutePointPayload(**ok)
    with pytest.raises(ValidationError):
        TripRoutePointPayload(**{**ok, "sequence": -1})
