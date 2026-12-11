"""Verify a clean PostgreSQL database after applying the Alembic head revision.

This integration smoke check complements (but does not replace) the backend test suite.
"""
from __future__ import annotations

import sys
import re
from pathlib import Path

# Running this file directly sets sys.path to backend/scripts; add backend root.
BACKEND_ROOT = Path(__file__).resolve().parents[1]
if str(BACKEND_ROOT) not in sys.path:
    sys.path.insert(0, str(BACKEND_ROOT))

from sqlalchemy import inspect, text

from app.db import Base, engine
from app import models  # noqa: F401 - register all ORM tables

EXPECTED_REVISION = "0009_google_identity"
EXPECTED_CLAIM_TOKEN_INDEX = "ix_sos_notification_deliveries_claim_token"


def main() -> None:
    if engine.dialect.name != "postgresql":
        raise SystemExit(f"Expected PostgreSQL, got {engine.dialect.name!r}")

    inspector = inspect(engine)
    actual_tables = set(inspector.get_table_names())
    expected_tables = set(Base.metadata.tables)
    missing_tables = sorted(expected_tables - actual_tables)
    if missing_tables:
        raise SystemExit(f"Missing tables after Alembic upgrade: {missing_tables}")

    # Verify the Google identity migration as part of the expected Alembic head.
    google_columns = {
        column["name"] for column in inspector.get_columns("google_identities")
    }
    required_google_columns = {"id", "user_id", "subject", "email", "created_at"}
    missing_google_columns = sorted(required_google_columns - google_columns)
    if missing_google_columns:
        raise SystemExit(
            "google_identities is missing required columns: "
            f"{missing_google_columns}"
        )

    google_indexes = inspector.get_indexes("google_identities")
    required_google_indexes = {
        "ix_google_identities_user_id": ["user_id"],
        "ix_google_identities_subject": ["subject"],
    }
    for index_name, expected_columns in required_google_indexes.items():
        index = next(
            (item for item in google_indexes if item.get("name") == index_name),
            None,
        )
        if (
            index is None
            or not index.get("unique")
            or index.get("column_names") != expected_columns
        ):
            raise SystemExit(
                "google_identities is missing the expected unique index "
                f"{index_name} on {expected_columns}"
            )

    with engine.connect() as connection:
        revision = connection.execute(
            text("SELECT version_num FROM alembic_version")
        ).scalar_one()
        server_version = connection.execute(text("SELECT version()")).scalar_one()

    if revision != EXPECTED_REVISION:
        raise SystemExit(
            f"Unexpected Alembic revision: expected {EXPECTED_REVISION}, got {revision}"
        )

    with engine.connect() as connection:
        invite_codes = connection.execute(
            text("SELECT code FROM invites")
        ).scalars().all()
    if any(re.fullmatch(r"[0-9a-f]{64}", code) is None for code in invite_codes):
        raise SystemExit("One or more invitation codes are not stored as SHA-256 digests")

    socket_columns = {
        column["name"] for column in inspector.get_columns("socket_tickets")
    }
    if "session_id" not in socket_columns:
        raise SystemExit("socket_tickets is missing the session_id binding column")
    socket_indexes = inspector.get_indexes("socket_tickets")
    if not any(
        index.get("name") == "ix_socket_tickets_session_id"
        and index.get("column_names") == ["session_id"]
        and not index.get("unique")
        for index in socket_indexes
    ):
        raise SystemExit("socket_tickets is missing its session_id lookup index")
    socket_foreign_keys = inspector.get_foreign_keys("socket_tickets")
    if not any(
        fk.get("constrained_columns") == ["session_id"]
        and fk.get("referred_table") == "refresh_sessions"
        and fk.get("referred_columns") == ["id"]
        for fk in socket_foreign_keys
    ):
        raise SystemExit("socket_tickets.session_id is missing its refresh_sessions foreign key")

    delivery_columns = {
        column["name"]
        for column in inspector.get_columns("sos_notification_deliveries")
    }
    required_delivery_columns = {"claimed_at", "claim_token"}
    missing_delivery_columns = sorted(required_delivery_columns - delivery_columns)
    if missing_delivery_columns:
        raise SystemExit(
            "Migration head is missing sos_notification_deliveries columns: "
            f"{missing_delivery_columns}"
        )

    claim_token_column = next(
        column for column in inspector.get_columns("sos_notification_deliveries")
        if column["name"] == "claim_token"
    )
    if claim_token_column["nullable"] is not True:
        raise SystemExit("sos_notification_deliveries.claim_token must be nullable")
    if getattr(claim_token_column["type"], "length", None) != 36:
        raise SystemExit("sos_notification_deliveries.claim_token must be VARCHAR(36)")

    delivery_indexes = inspector.get_indexes("sos_notification_deliveries")
    claim_token_index = next(
        (index for index in delivery_indexes
         if index["name"] == EXPECTED_CLAIM_TOKEN_INDEX),
        None,
    )
    if claim_token_index is None:
        raise SystemExit(
            f"Migration head is missing index {EXPECTED_CLAIM_TOKEN_INDEX}"
        )
    if claim_token_index.get("unique"):
        raise SystemExit(
            f"Index {EXPECTED_CLAIM_TOKEN_INDEX} must be non-unique"
        )
    if claim_token_index.get("column_names") != ["claim_token"]:
        raise SystemExit(
            f"Index {EXPECTED_CLAIM_TOKEN_INDEX} must cover only claim_token"
        )

    def has_unique_constraint(table: str, expected_columns: set[str]) -> bool:
        constraints = inspector.get_unique_constraints(table)
        indexes = inspector.get_indexes(table)
        unique_constraints = (
            set(item.get("column_names") or []) for item in constraints
        )
        unique_indexes = (
            set(item.get("column_names") or [])
            for item in indexes
            if item.get("unique")
        )
        return any(
            columns == expected_columns
            for columns in (*unique_constraints, *unique_indexes)
        )

    required_unique_constraints = (
        ("users", {"email"}),
        ("refresh_sessions", {"token_hash"}),
        ("sync_operations", {"user_id", "operation_id"}),
        ("sos_notification_deliveries", {"event_id", "recipient_user_id"}),
    )
    for table, columns in required_unique_constraints:
        if not has_unique_constraint(table, columns):
            raise SystemExit(
                f"Missing unique constraint on {table}: {sorted(columns)}"
            )

    # Exercise a real PostgreSQL transaction and verify the inserted value is visible.
    with engine.begin() as connection:
        connection.execute(
            text("CREATE TEMPORARY TABLE lifetrack_ci_transaction_probe (value INTEGER) ON COMMIT DROP")
        )
        connection.execute(
            text("INSERT INTO lifetrack_ci_transaction_probe (value) VALUES (42)")
        )
        value = connection.execute(
            text("SELECT value FROM lifetrack_ci_transaction_probe")
        ).scalar_one()
        if value != 42:
            raise SystemExit("PostgreSQL transaction probe returned an unexpected value")

    print(f"PostgreSQL server: {server_version}")
    print(f"Alembic revision: {revision}")
    print("Verified WebSocket ticket/session binding, index, and foreign key")
    print(f"Verified ORM tables: {len(expected_tables)}")
    print(
        "Verified SOS delivery lease columns and fencing-token index: "
        f"{EXPECTED_CLAIM_TOKEN_INDEX}"
    )
    print("PostgreSQL schema, required constraints, and transaction probe: SUCCESS")


if __name__ == "__main__":
    main()
