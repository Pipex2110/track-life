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

TABLE = "google_identities"
INDEXES = {
    "ix_google_identities_user_id": ["user_id"],
    "ix_google_identities_subject": ["subject"],
}


def upgrade():
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    tables = set(inspector.get_table_names())

    # Some supported bootstrap/test paths create current SQLAlchemy metadata
    # before Alembic reaches head. In that case the table may already exist.
    if TABLE not in tables:
        op.create_table(
            TABLE,
            sa.Column("id", sa.Integer(), primary_key=True),
            sa.Column("user_id", sa.Integer(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
            sa.Column("subject", sa.String(length=255), nullable=False),
            sa.Column("email", sa.String(length=320), nullable=False),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        )

    inspector = sa.inspect(bind)
    columns = {column["name"] for column in inspector.get_columns(TABLE)}
    required_columns = {"id", "user_id", "subject", "email", "created_at"}
    if not required_columns.issubset(columns):
        missing = sorted(required_columns - columns)
        raise RuntimeError(f"{TABLE} exists but is missing required columns: {missing}")

    indexes = {index["name"] for index in inspector.get_indexes(TABLE)}
    for index_name, column_names in INDEXES.items():
        if index_name not in indexes:
            op.create_index(index_name, TABLE, column_names, unique=True)


def downgrade():
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if TABLE not in set(inspector.get_table_names()):
        return

    indexes = {index["name"] for index in inspector.get_indexes(TABLE)}
    for index_name in INDEXES:
        if index_name in indexes:
            op.drop_index(index_name, table_name=TABLE)
    op.drop_table(TABLE)
