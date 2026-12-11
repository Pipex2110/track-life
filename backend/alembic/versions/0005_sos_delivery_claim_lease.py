"""Add a lease timestamp for safely claiming SOS notification deliveries.

Revision ID: 0005_sos_delivery_claim_lease
Revises: 0004_sos_notification_outbox
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy import inspect

revision = "0005_sos_delivery_claim_lease"
down_revision = "0004_sos_notification_outbox"
branch_labels = None
depends_on = None

def upgrade():
    columns = {c["name"] for c in inspect(op.get_bind()).get_columns("sos_notification_deliveries")}
    if "claimed_at" not in columns:
        op.add_column("sos_notification_deliveries", sa.Column("claimed_at", sa.DateTime(timezone=True), nullable=True))
        op.create_index("ix_sos_notification_deliveries_claimed_at", "sos_notification_deliveries", ["claimed_at"])

def downgrade():
    op.drop_index("ix_sos_notification_deliveries_claimed_at", table_name="sos_notification_deliveries")
    op.drop_column("sos_notification_deliveries", "claimed_at")
