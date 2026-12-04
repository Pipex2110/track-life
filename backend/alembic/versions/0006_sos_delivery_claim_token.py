"""Add a fencing token to SOS notification delivery leases.

Revision ID: 0006_sos_delivery_claim_token
Revises: 0005_sos_delivery_claim_lease
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy import inspect

revision = "0006_sos_delivery_claim_token"
down_revision = "0005_sos_delivery_claim_lease"
branch_labels = None
depends_on = None


def upgrade():
    columns = {column["name"] for column in inspect(op.get_bind()).get_columns(
        "sos_notification_deliveries"
    )}
    if "claim_token" not in columns:
        op.add_column(
            "sos_notification_deliveries",
            sa.Column("claim_token", sa.String(length=36), nullable=True),
        )
        op.create_index(
            "ix_sos_notification_deliveries_claim_token",
            "sos_notification_deliveries",
            ["claim_token"],
        )


def downgrade():
    op.drop_index(
        "ix_sos_notification_deliveries_claim_token",
        table_name="sos_notification_deliveries",
    )
    op.drop_column("sos_notification_deliveries", "claim_token")
