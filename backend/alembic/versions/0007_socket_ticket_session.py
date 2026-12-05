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
    op.add_column("socket_tickets", sa.Column("session_id", sa.Integer(), nullable=True))
    op.create_index("ix_socket_tickets_session_id", "socket_tickets", ["session_id"], unique=False)
    op.create_foreign_key(
        "fk_socket_tickets_session_id_refresh_sessions",
        "socket_tickets",
        "refresh_sessions",
        ["session_id"],
        ["id"],
        ondelete="CASCADE",
    )


def downgrade():
    op.drop_constraint("fk_socket_tickets_session_id_refresh_sessions", "socket_tickets", type_="foreignkey")
    op.drop_index("ix_socket_tickets_session_id", table_name="socket_tickets")
    op.drop_column("socket_tickets", "session_id")
