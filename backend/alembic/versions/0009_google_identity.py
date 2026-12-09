"""Persist verified Google identities linked to Life Track users.

Revision ID: 0009_google_identity
Revises: 0008_hash_invite_codes
"""
from alembic import op
import sqlalchemy as sa

revision = "0009_google_identity"
down_revision = "0008_hash_invite_codes"
branch_labels = None
depends_on = None


def upgrade():
    op.create_table(
        "google_identities",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("user_id", sa.Integer(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("subject", sa.String(length=255), nullable=False),
        sa.Column("email", sa.String(length=320), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("user_id", name="uq_google_identity_user_id"),
        sa.UniqueConstraint("subject", name="uq_google_identity_subject"),
    )
    op.create_index("ix_google_identities_user_id", "google_identities", ["user_id"])
    op.create_index("ix_google_identities_subject", "google_identities", ["subject"])


def downgrade():
    op.drop_index("ix_google_identities_subject", table_name="google_identities")
    op.drop_index("ix_google_identities_user_id", table_name="google_identities")
    op.drop_table("google_identities")
