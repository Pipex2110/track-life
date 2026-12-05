"""Bind WebSocket tickets to a refresh session.

Revision ID: 0007_socket_ticket_session
Revises: 0006_sos_delivery_claim_token
"""
from alembic import op
import sqlalchemy as sa

revision = "0007_socket_ticket_session"
down_revision = "0006_sos_delivery_claim_token"
branch_labels = None
depends_on = None


def upgrade():
    # Some test/bootstrap paths create the current SQLAlchemy metadata before
    # running Alembic. Make this migration safe for both fresh and pre-created
    # schemas without weakening the resulting schema constraints.
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    columns = {column["name"] for column in inspector.get_columns("socket_tickets")}
    if "session_id" not in columns:
        op.add_column("socket_tickets", sa.Column("session_id", sa.Integer(), nullable=True))

    inspector = sa.inspect(bind)
    indexes = inspector.get_indexes("socket_tickets")
    if not any(index.get("name") == "ix_socket_tickets_session_id" for index in indexes):
        op.create_index("ix_socket_tickets_session_id", "socket_tickets", ["session_id"], unique=False)

    foreign_keys = inspector.get_foreign_keys("socket_tickets")
    has_session_fk = any(
        fk.get("constrained_columns") == ["session_id"]
        and fk.get("referred_table") == "refresh_sessions"
        and fk.get("referred_columns") == ["id"]
        for fk in foreign_keys
    )
    if not has_session_fk:
        op.create_foreign_key(
            "fk_socket_tickets_session_id_refresh_sessions",
            "socket_tickets",
            "refresh_sessions",
            ["session_id"],
            ["id"],
            ondelete="CASCADE",
        )


def downgrade():
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    for foreign_key in inspector.get_foreign_keys("socket_tickets"):
        if (foreign_key.get("constrained_columns") == ["session_id"]
                and foreign_key.get("referred_table") == "refresh_sessions"):
            if foreign_key.get("name"):
                op.drop_constraint(foreign_key["name"], "socket_tickets", type_="foreignkey")

    inspector = sa.inspect(bind)
    for index in inspector.get_indexes("socket_tickets"):
        if index.get("column_names") == ["session_id"] and index.get("name"):
            op.drop_index(index["name"], table_name="socket_tickets")

    columns = {column["name"] for column in sa.inspect(bind).get_columns("socket_tickets")}
    if "session_id" in columns:
        op.drop_column("socket_tickets", "session_id")
