"""Hash existing circle invitation codes at rest.

Revision ID: 0008_hash_invite_codes
Revises: 0007_socket_ticket_session

The migration is intentionally irreversible: the raw invitation capability
cannot be reconstructed from its digest.
"""
import hashlib

from alembic import op
import sqlalchemy as sa

revision = "0008_hash_invite_codes"
down_revision = "0007_socket_ticket_session"
branch_labels = None
depends_on = None


def upgrade():
    bind = op.get_bind()
    rows = bind.execute(sa.text("SELECT id, code FROM invites")).fetchall()
    for row in rows:
        digest = hashlib.sha256(row.code.encode("utf-8")).hexdigest()
        bind.execute(
            sa.text("UPDATE invites SET code = :code WHERE id = :id"),
            {"code": digest, "id": row.id},
        )


def downgrade():
    raise RuntimeError(
        "La migración de hashes de invitaciones es irreversible: "
        "los códigos originales no pueden recuperarse."
    )
