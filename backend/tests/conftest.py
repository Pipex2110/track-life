import os
import sys
from pathlib import Path

# La configuración se lee al importar `app`; debe fijarse antes.
os.environ["DATABASE_URL"] = os.getenv("LIFETRACK_TEST_DATABASE_URL", "sqlite://")
os.environ["RATE_LIMIT_ENABLED"] = "false"
os.environ["MAINTENANCE_INTERVAL_MINUTES"] = "0"
os.environ["ENVIRONMENT"] = "development"

BACKEND_ROOT = Path(__file__).resolve().parents[1]
if str(BACKEND_ROOT) not in sys.path:
    sys.path.insert(0, str(BACKEND_ROOT))

import itertools  # noqa: E402

import pytest  # noqa: E402

from app import main, models  # noqa: E402
from app.db import Base, SessionLocal, engine  # noqa: E402
from app.ratelimit import limiter  # noqa: E402


@pytest.fixture()
def db_session():
    Base.metadata.drop_all(bind=engine)
    Base.metadata.create_all(bind=engine)
    limiter.reset()
    session = SessionLocal()
    try:
        yield session
    finally:
        session.close()
        Base.metadata.drop_all(bind=engine)


_counter = itertools.count(1)


@pytest.fixture()
def user_factory(db_session):
    def make(**kwargs):
        n = next(_counter)
        data = dict(email=f"user{n}@example.com", display_name=f"Usuario {n}",
                    password_hash=main.passwords.hash("contraseña-segura-123"))
        data.update(kwargs)
        user = models.User(**data)
        db_session.add(user)
        db_session.commit()
        db_session.refresh(user)
        return user
    return make


@pytest.fixture()
def circle_factory(db_session):
    def make(**kwargs):
        data = dict(name="Familia")
        data.update(kwargs)
        circle = models.Circle(**data)
        db_session.add(circle)
        db_session.commit()
        db_session.refresh(circle)
        return circle
    return make


@pytest.fixture()
def membership_factory(db_session):
    def make(**kwargs):
        membership = models.Membership(**kwargs)
        db_session.add(membership)
        db_session.commit()
        db_session.refresh(membership)
        return membership
    return make


@pytest.fixture()
def client(db_session):
    """Cliente HTTP de pruebas que reutiliza la sesión de `db_session`."""
    from fastapi.testclient import TestClient

    def override():
        yield db_session

    main.app.dependency_overrides[main.get_db] = override
    try:
        yield TestClient(main.app)
    finally:
        main.app.dependency_overrides.clear()


@pytest.fixture()
def auth_headers(db_session):
    def make(user):
        tokens = main.token_pair(user.id, db_session)
        return {"Authorization": f"Bearer {tokens['access_token']}"}
    return make
