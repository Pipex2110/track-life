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

TABLE_NAME = "sos_notification_deliveries"
COLUMN_NAME = "claim_token"
INDEX_NAME = "ix_sos_notification_deliveries_claim_token"


def upgrade():
    bind = op.get_bind()
    inspector = inspect(bind)
    columns = {column["name"] for column in inspector.get_columns(TABLE_NAME)}

    if COLUMN_NAME not in columns:
        op.add_column(
            TABLE_NAME,
            sa.Column(COLUMN_NAME, sa.String(length=36), nullable=True),
        )

    # Check the index independently from the column. This also repairs a
    # partially provisioned schema where the nullable column already exists.
    indexes = {index["name"] for index in inspect(bind).get_indexes(TABLE_NAME)}
    if INDEX_NAME not in indexes:
        op.create_index(INDEX_NAME, TABLE_NAME, [COLUMN_NAME], unique=False)


def downgrade():
    bind = op.get_bind()
    indexes = {index["name"] for index in inspect(bind).get_indexes(TABLE_NAME)}
    if INDEX_NAME in indexes:
        op.drop_index(INDEX_NAME, table_name=TABLE_NAME)

    columns = {column["name"] for column in inspect(bind).get_columns(TABLE_NAME)}
    if COLUMN_NAME in columns:
        op.drop_column(TABLE_NAME, COLUMN_NAME)
