"""Add email auth codes and registered device tokens.

Revision ID: 0002_auth_devices
Revises: 0001_baseline
"""
from alembic import op
from sqlalchemy import inspect, Boolean, Column, false
from app import models

revision = "0002_auth_devices"
down_revision = "0001_baseline"
branch_labels = None
depends_on = None

def upgrade():
    bind = op.get_bind()
    inspector = inspect(bind)
    # 0001 is a metadata baseline: on a brand-new DB it may already create
    # current metadata. checkfirst keeps this migration safe in both paths.
    if "email_verified" not in {c["name"] for c in inspector.get_columns("users")}:
        op.add_column("users", Column("email_verified", Boolean(), nullable=False, server_default=false()))
    models.AuthCode.__table__.create(bind, checkfirst=True)
    models.DeviceToken.__table__.create(bind, checkfirst=True)

def downgrade():
    bind = op.get_bind()
    models.DeviceToken.__table__.drop(bind, checkfirst=True)
    models.AuthCode.__table__.drop(bind, checkfirst=True)
    inspector = inspect(bind)
    if "email_verified" in {c["name"] for c in inspector.get_columns("users")}:
        op.drop_column("users", "email_verified")
