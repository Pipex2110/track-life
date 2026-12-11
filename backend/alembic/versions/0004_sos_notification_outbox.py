"""Persist per-recipient SOS notification delivery and acknowledgement state.

Revision ID: 0004_sos_notification_outbox
Revises: 0003_auth_code_attempts
"""
from alembic import op
from sqlalchemy import inspect
from app.models import SosNotificationDelivery

revision = "0004_sos_notification_outbox"
down_revision = "0003_auth_code_attempts"
branch_labels = None
depends_on = None


def upgrade():
    bind = op.get_bind()
    if "sos_notification_deliveries" not in inspect(bind).get_table_names():
        SosNotificationDelivery.__table__.create(bind=bind)


def downgrade():
    SosNotificationDelivery.__table__.drop(bind=op.get_bind(), checkfirst=True)
