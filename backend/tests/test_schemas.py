import pytest
from pydantic import ValidationError
from app.schemas import RegisterIn, LocationIn, SyncOperationIn, SosIn, SosResolveIn, TripRouteBatchPayload


def test_register_requires_valid_email_and_strong_minimum_length():
    RegisterIn(email="person@example.com", display_name="Persona", password="1234567890")
    with pytest.raises(ValidationError):
        RegisterIn(email="not-an-email", display_name="Persona", password="1234567890")
    with pytest.raises(ValidationError):
        RegisterIn(email="person@example.com", display_name="Persona", password="short")


def test_location_accepts_only_two_product_activity_states():
    LocationIn(latitude=9.9, longitude=-84.1, activity="A pie")
    LocationIn(latitude=9.9, longitude=-84.1, activity="En vehículo")
    with pytest.raises(ValidationError):
        LocationIn(latitude=9.9, longitude=-84.1, activity="Bicicleta")


def test_sync_requires_supported_type_and_operation_id():
    SyncOperationIn(operation_id="operation-123", type="location", payload={"latitude": 9.9})
    with pytest.raises(ValidationError):
        SyncOperationIn(operation_id="short", type="location", payload={})
    with pytest.raises(ValidationError):
        SyncOperationIn(operation_id="operation-123", type="unknown", payload={})


def test_sos_status_is_limited_to_resolved_or_cancelled():
    SosResolveIn(status="resolved")
    SosResolveIn(status="cancelled")
    with pytest.raises(ValidationError):
        SosResolveIn(status="active")


def test_trip_summary_requires_consistent_times_and_speeds():
    from app.schemas import TripSummaryPayload
    base = {
        "client_trip_id": "local-trip-001",
        "start_time_ms": 1000,
        "end_time_ms": 2000,
        "distance_meters": 1200,
        "duration_seconds": 300,
        "average_speed_kmh": 14.4,
        "max_speed_kmh": 42.0,
    }
    TripSummaryPayload(**base)
    with pytest.raises(ValidationError):
        TripSummaryPayload(**{**base, "end_time_ms": 500})
    with pytest.raises(ValidationError):
        TripSummaryPayload(**{**base, "max_speed_kmh": 10.0})
    with pytest.raises(ValidationError):
        TripSummaryPayload(**{**base, "start_latitude": 91})


def test_location_accuracy_must_be_non_negative():
    with pytest.raises(ValidationError):
        LocationIn(latitude=9.9, longitude=-84.1, accuracy_m=-5)


def test_route_batch_validates_points_and_activity():
    payload = TripRouteBatchPayload(client_trip_id="trip-001", points=[{
        "point_id": "1", "sequence": 0, "recorded_at_ms": 1000,
        "latitude": 9.9, "longitude": -84.1, "accuracy_m": 8.0,
        "speed_kmh": 25.0, "activity": "En vehículo"
    }])
    assert len(payload.points) == 1
    with pytest.raises(ValidationError):
        TripRouteBatchPayload(client_trip_id="trip-001", points=[{
            "point_id": "1", "sequence": 0, "recorded_at_ms": 1000,
            "latitude": 9.9, "longitude": -84.1, "activity": "Bicicleta"
        }])


def test_sos_payload_validates_coordinates_and_circle():
    SosIn(circle_id=1, latitude=9.9, longitude=-84.1)
    SosIn()  # SOS sin círculo/ubicación puede conservarse como evento personal local.
    with pytest.raises(ValidationError):
        SosIn(circle_id=0)
    with pytest.raises(ValidationError):
        SosIn(latitude=91, longitude=-84.1)
    with pytest.raises(ValidationError):
        SosIn(latitude=9.9)
    with pytest.raises(ValidationError):
        SosIn(longitude=-84.1)
    with pytest.raises(ValidationError):
        SosIn(message="")



def test_sync_rejects_payload_over_one_mib():
    from app.schemas import SyncIn

    with pytest.raises(ValidationError, match="1 MiB"):
        SyncIn(operations=[{
            "operation_id": "large-payload-001",
            "type": "sos",
            "payload": {"message": "x" * (1024 * 1024)},
        }])


def test_sync_accepts_payload_within_one_mib():
    from app.schemas import SyncIn

    result = SyncIn(operations=[{
        "operation_id": "small-payload-001",
        "type": "sos",
        "payload": {"message": "Necesito ayuda"},
    }])
    assert len(result.operations) == 1
