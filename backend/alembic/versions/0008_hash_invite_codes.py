"""Hash existing circle invitation codes at rest.

Revision ID: 0008_hash_invite_codes
Revises: 0007_socket_ticket_session

The data transformation is irreversible: raw capabilities cannot be recovered.
The downgrade is intentionally a no-op so schema downgrade tests can continue;
it does not restore plaintext codes. The upgrade is idempotent, which allows
downgrade/re-upgrade cycles without hashing an existing digest a second time.
"""
import hashlib
import re

from alembic import op
import sqlalchemy as sa

revision = "0008_hash_invite_codes"
down_revision = "0007_socket_ticket_session"
branch_labels = None
depends_on = None

_SHA256_HEX = re.compile(r"^[0-9a-f]{64}$")


def upgrade():
    bind = op.get_bind()
    rows = bind.execute(sa.text("SELECT id, code FROM invites")).fetchall()
    for row in rows:
        # Idempotence matters when Alembic is downgraded and upgraded again:
        # an existing digest must never be transformed into a digest of itself.
        if _SHA256_HEX.fullmatch(row.code):
            continue
        digest = hashlib.sha256(row.code.encode("utf-8")).hexdigest()
        bind.execute(
            sa.text("UPDATE invites SET code = :code WHERE id = :id"),
            {"code": digest, "id": row.id},
        )


def downgrade():
    # SHA-256 is one-way. Keep stored digests unchanged while allowing Alembic
    # to move the schema revision for integration downgrade/re-upgrade checks.
    # Deployments must not roll back to application code that expects plaintext.
    pass
