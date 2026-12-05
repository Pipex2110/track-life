"""Track failed auth-code attempts to prevent 6-digit code brute force."""
from alembic import op
from sqlalchemy import Column, Integer
from sqlalchemy import inspect

revision = "0003_auth_code_attempts"
down_revision = "0002_auth_devices"
branch_labels = None
depends_on = None

def upgrade():
    bind = op.get_bind()
    inspector = inspect(bind)
    if "attempts" not in {c["name"] for c in inspector.get_columns("auth_codes")}:
        op.add_column("auth_codes", Column("attempts", Integer(), nullable=False, server_default="0"))

def downgrade():
    bind = op.get_bind()
    inspector = inspect(bind)
    if "attempts" in {c["name"] for c in inspector.get_columns("auth_codes")}:
        op.drop_column("auth_codes", "attempts")
