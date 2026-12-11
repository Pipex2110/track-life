import asyncio
import hashlib
import hmac
import logging
import weakref
from contextlib import asynccontextmanager
from datetime import datetime, timedelta, timezone
from secrets import token_urlsafe, randbelow
from uuid import uuid4

import jwt
from fastapi import FastAPI, Depends, HTTPException, WebSocket, WebSocketDisconnect
from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials
from pwdlib import PasswordHash
from google.auth.transport.requests import Request as GoogleRequest
from google.oauth2 import id_token as google_id_token
from sqlalchemy import select, delete, update, text, func
from sqlalchemy.orm import Session

from . import models, schemas
from .config import settings
from .db import Base, engine, get_db, SessionLocal
from .maintenance import purge_expired
from .ratelimit import auth_rate_limit, allow_websocket_handshake, enforce_sos_rate_limit
from .notifications import send_auth_code_email, send_fcm

VERSION = "0.32.19-dev"
log = logging.getLogger("lifetrack")


async def _maintenance_loop():
    interval = settings.maintenance_interval_minutes * 60
    while True:
        try:
            with SessionLocal() as db:
                counts = await asyncio.to_thread(purge_expired, db)
            log.info("Mantenimiento: %s", counts)
        except Exception:  # pragma: no cover - no debe tumbar la API
            log.exception("Falló la limpieza periódica")
        await asyncio.sleep(interval)


async def _sos_notification_loop():
    """Poll the durable SOS outbox frequently, independently from slow maintenance."""
    while True:
        try:
            delivered = await asyncio.to_thread(_process_sos_notification_outbox)
            if delivered:
                log.info("Notificaciones SOS aceptadas por FCM: %s", delivered)
        except Exception:  # pragma: no cover - delivery worker must never crash the API
            log.exception("Falló el procesador de notificaciones SOS")
        await asyncio.sleep(30)


@asynccontextmanager
async def lifespan(_: FastAPI):
    # En desarrollo/test se crean tablas automáticamente para facilitar pruebas locales.
    # En producción el esquema se gestiona exclusivamente con Alembic antes de arrancar
    # el proceso API; nunca se muta el esquema implícitamente durante el startup.
    if settings.environment.lower() != "production":
        Base.metadata.create_all(bind=engine)
    tasks = [asyncio.create_task(_sos_notification_loop())]
    if settings.maintenance_interval_minutes > 0:
        tasks.append(asyncio.create_task(_maintenance_loop()))
    try:
        yield
    finally:
        for task in tasks:
            task.cancel()


app = FastAPI(title="Life Track API", version=VERSION,
              description="API privada para cuentas, círculos, ubicación y SOS", lifespan=lifespan)
passwords = PasswordHash.recommended()
bearer = HTTPBearer()

class LiveHub:
    MAX_CONNECTIONS_PER_CIRCLE = 100
    MAX_CONNECTIONS_TOTAL = 500
    # Fan-out is concurrent, so this bounds one broadcast/revocation rather than N * timeout.
    SOCKET_IO_TIMEOUT_SECONDS = 10.0

    def __init__(self):
        self.connections: dict[int, dict[WebSocket, tuple[int, int]]] = {}
        self._pending_by_circle: dict[int, int] = {}
        self._pending_total = 0
        self._join_lock = asyncio.Lock()
        # Reference-counted locks prevent cleanup from creating two locks for one socket.
        self._send_locks: dict[WebSocket, tuple[asyncio.Lock, int]] = {}

    @property
    def connection_count(self) -> int:
        return sum(len(items) for items in self.connections.values())

    async def join(self, circle_id: int, ws: WebSocket, user_id: int, session_id: int) -> bool:
        async with self._join_lock:
            current_count = len(self.connections.get(circle_id, {}))
            pending_circle = self._pending_by_circle.get(circle_id, 0)
            if (current_count + pending_circle >= self.MAX_CONNECTIONS_PER_CIRCLE
                    or self.connection_count + self._pending_total >= self.MAX_CONNECTIONS_TOTAL):
                accepted = False
            else:
                self._pending_by_circle[circle_id] = pending_circle + 1
                self._pending_total += 1
                accepted = True
        if not accepted:
            await ws.close(code=1013, reason="Servidor ocupado; reintenta más tarde")
            return False
        try:
            await ws.accept()
        except BaseException:
            async with self._join_lock:
                self._release_pending(circle_id)
            raise
        async with self._join_lock:
            self._release_pending(circle_id)
            self.connections.setdefault(circle_id, {})[ws] = (user_id, session_id)
        return True

    def _release_pending(self, circle_id: int) -> None:
        pending = self._pending_by_circle.get(circle_id, 0)
        if pending <= 1:
            self._pending_by_circle.pop(circle_id, None)
        else:
            self._pending_by_circle[circle_id] = pending - 1
        self._pending_total = max(0, self._pending_total - 1)

    def _leave_unlocked(self, circle_id: int, ws: WebSocket) -> None:
        members = self.connections.get(circle_id)
        if members is not None:
            members.pop(ws, None)
            if not members:
                self.connections.pop(circle_id, None)

    @asynccontextmanager
    async def _socket_send_lock(self, ws: WebSocket):
        state = self._send_locks.get(ws)
        lock, users = state if state is not None else (asyncio.Lock(), 0)
        self._send_locks[ws] = (lock, users + 1)
        try:
            async with lock:
                yield
        finally:
            current = self._send_locks.get(ws)
            if current is not None and current[0] is lock:
                remaining = current[1] - 1
                if remaining > 0:
                    self._send_locks[ws] = (lock, remaining)
                elif any(ws in members for members in self.connections.values()):
                    self._send_locks[ws] = (lock, 0)
                else:
                    self._send_locks.pop(ws, None)

    async def leave(self, circle_id: int, ws: WebSocket):
        async with self._join_lock:
            self._leave_unlocked(circle_id, ws)
        async with self._socket_send_lock(ws):
            pass

    async def _send_one(self, circle_id: int, ws: WebSocket, payload: dict) -> bool:
        async with self._socket_send_lock(ws):
            async with self._join_lock:
                connected = ws in self.connections.get(circle_id, {})
            if not connected:
                return False
            try:
                await asyncio.wait_for(ws.send_json(payload), timeout=self.SOCKET_IO_TIMEOUT_SECONDS)
                return True
            except Exception:
                async with self._join_lock:
                    self._leave_unlocked(circle_id, ws)
                try:
                    await asyncio.wait_for(
                        ws.close(code=1011, reason="Conexión inestable"),
                        timeout=self.SOCKET_IO_TIMEOUT_SECONDS,
                    )
                except Exception:
                    pass
                return False

    async def send_to(self, circle_id: int, ws: WebSocket, payload: dict) -> bool:
        """Send control frames through the same per-socket lock as broadcasts."""
        return await self._send_one(circle_id, ws, payload)

    async def _close_one(self, ws: WebSocket, reason: str) -> None:
        async with self._socket_send_lock(ws):
            try:
                await asyncio.wait_for(
                    ws.close(code=1008, reason=reason),
                    timeout=self.SOCKET_IO_TIMEOUT_SECONDS,
                )
            except Exception:
                pass

    async def _close_targets(self, targets, reason: str) -> None:
        if targets:
            await asyncio.gather(
                *(self._close_one(ws, reason) for ws in targets),
                return_exceptions=True,
            )

    async def disconnect_user(self, circle_id: int, user_id: int):
        async with self._join_lock:
            members = self.connections.get(circle_id, {})
            targets = [ws for ws, identity in tuple(members.items()) if identity[0] == user_id]
            for ws in targets:
                self._leave_unlocked(circle_id, ws)
        await self._close_targets(targets, "Ya no perteneces a este círculo")

    async def disconnect_all_user(self, user_id: int):
        async with self._join_lock:
            circle_ids = tuple(
                circle_id for circle_id, members in self.connections.items()
                if any(identity[0] == user_id for identity in members.values())
            )
        if circle_ids:
            await asyncio.gather(
                *(self.disconnect_user(circle_id, user_id) for circle_id in circle_ids),
                return_exceptions=True,
            )

    async def disconnect_session(self, user_id: int, session_id: int):
        async with self._join_lock:
            targets = [
                (circle_id, ws)
                for circle_id, members in tuple(self.connections.items())
                for ws, identity in tuple(members.items())
                if identity == (user_id, session_id)
            ]
            for circle_id, ws in targets:
                self._leave_unlocked(circle_id, ws)
        await self._close_targets([ws for _, ws in targets], "La sesión fue cerrada")

    async def disconnect_circle(self, circle_id: int):
        async with self._join_lock:
            targets = tuple(self.connections.get(circle_id, {}))
            for ws in targets:
                self._leave_unlocked(circle_id, ws)
        await self._close_targets(targets, "El círculo fue eliminado")

    async def broadcast(self, circle_id: int, payload: dict):
        async with self._join_lock:
            targets = tuple(self.connections.get(circle_id, {}))
        if targets:
            await asyncio.gather(
                *(self._send_one(circle_id, ws, payload) for ws in targets),
                return_exceptions=True,
            )
hub = LiveHub()
# Serialize WebSocket registration against credential revocation per account.
# Locks are retained only while an operation is using or waiting on them.
# This avoids an unbounded per-user lock registry in long-lived API processes.
_user_session_locks: weakref.WeakValueDictionary[int, asyncio.Lock] = weakref.WeakValueDictionary()

def _user_session_lock(user_id: int) -> asyncio.Lock:
    lock = _user_session_locks.get(user_id)
    if lock is None:
        lock = asyncio.Lock()
        _user_session_locks[user_id] = lock
    return lock

# Serialize location publication with sharing changes for the same account.
# A per-user lock covers every circle and is held through the realtime broadcast,
# so a location is either delivered before revocation or not delivered at all.
_user_sharing_locks: weakref.WeakValueDictionary[int, asyncio.Lock] = weakref.WeakValueDictionary()

def _user_sharing_lock(user_id: int) -> asyncio.Lock:
    lock = _user_sharing_locks.get(user_id)
    if lock is None:
        lock = asyncio.Lock()
        _user_sharing_locks[user_id] = lock
    return lock

def token_for(user_id: int, session_id: int):
    """Issue an access JWT bound to one durable refresh-session record."""
    exp = datetime.now(timezone.utc) + timedelta(minutes=settings.access_token_minutes)
    return jwt.encode(
        {"sub": str(user_id), "sid": session_id, "exp": exp, "type": "access"},
        settings.jwt_secret,
        algorithm="HS256",
    )

def refresh_hash(value: str) -> str:
    # Refresh tokens and socket tickets have high entropy; an ordinary digest is
    # sufficient to avoid storing the bearer secret in the database.
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def auth_code_hash(value: str, user_id: int, purpose: str) -> str:
    # Email codes have only six decimal digits. A plain SHA-256 digest would let
    # anyone with a database dump enumerate all one million candidates offline.
    # Bind the HMAC to the user and purpose as well as the code: code_hash is
    # globally unique in the database, and equal codes for different users must
    # not collide or invalidate one another.
    key = settings.jwt_secret.encode("utf-8")
    message = f"lifetrack-auth-code-v1:{user_id}:{purpose}:{value}".encode("utf-8")
    return hmac.new(key, message, hashlib.sha256).hexdigest()


def _as_utc(value: datetime) -> datetime:
    """Normalize DB datetimes; SQLite may return naive values for timezone columns."""
    if value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc)

def token_pair(user_id: int, db: Session):
    raw = token_urlsafe(48)
    session = models.RefreshSession(
        user_id=user_id,
        token_hash=refresh_hash(raw),
        expires_at=datetime.now(timezone.utc) + timedelta(days=settings.refresh_token_days)
    )
    db.add(session)
    db.commit()
    db.refresh(session)
    return {
        "access_token": token_for(user_id, session.id),
        "refresh_token": raw,
        "token_type": "bearer",
        "expires_in": settings.access_token_minutes * 60
    }

def current_user(creds: HTTPAuthorizationCredentials = Depends(bearer), db: Session = Depends(get_db)):
    try:
        payload = jwt.decode(creds.credentials, settings.jwt_secret, algorithms=["HS256"])
        if payload.get("type") != "access":
            raise ValueError()
        user_id = int(payload["sub"])
        session_id = int(payload["sid"])
        session = db.scalar(select(models.RefreshSession).where(
            models.RefreshSession.id == session_id,
            models.RefreshSession.user_id == user_id,
            models.RefreshSession.revoked_at.is_(None),
        ))
        if not session or _as_utc(session.expires_at) <= datetime.now(timezone.utc):
            raise ValueError()
        user = db.get(models.User, user_id)
    except Exception:
        raise HTTPException(status_code=401, detail="Sesión inválida o vencida")
    if not user or not user.active:
        raise HTTPException(status_code=401, detail="Cuenta no disponible")
    return user

def current_session_id(creds: HTTPAuthorizationCredentials = Depends(bearer), user: models.User = Depends(current_user)) -> int:
    """Return the durable session id from an access token already validated by current_user."""
    payload = jwt.decode(creds.credentials, settings.jwt_secret, algorithms=["HS256"])
    return int(payload["sid"])

def issue_auth_code(db: Session, user: models.User, purpose: str) -> str:
    now = datetime.now(timezone.utc)
    active = db.scalars(select(models.AuthCode).where(
        models.AuthCode.user_id == user.id, models.AuthCode.purpose == purpose,
        models.AuthCode.consumed_at.is_(None)
    )).all()
    for item in active:
        item.consumed_at = now
    raw = f"{randbelow(1_000_000):06d}"
    db.add(models.AuthCode(user_id=user.id, purpose=purpose,
        code_hash=auth_code_hash(raw, user.id, purpose),
        expires_at=now + timedelta(minutes=settings.auth_code_minutes)))
    db.commit()
    return raw

def consume_auth_code(db: Session, user: models.User, purpose: str, raw_code: str):
    now = datetime.now(timezone.utc)
    # Fetch the newest active code for the user/purpose without filtering by the
    # supplied code, so failed guesses can be counted and rate-limited.
    item = db.scalar(select(models.AuthCode).where(
        models.AuthCode.user_id == user.id, models.AuthCode.purpose == purpose,
        models.AuthCode.consumed_at.is_(None)
    ).order_by(models.AuthCode.created_at.desc()).with_for_update())
    expires_at = item.expires_at if item and item.expires_at.tzinfo else (item.expires_at.replace(tzinfo=timezone.utc) if item else now)
    if not item or expires_at <= now or item.attempts >= 5:
        if item and item.attempts >= 5 and item.consumed_at is None:
            item.consumed_at = now
            db.commit()
        raise HTTPException(400, "Código inválido o vencido")
    if not hmac.compare_digest(auth_code_hash(raw_code, user.id, purpose), item.code_hash):
        item.attempts += 1
        if item.attempts >= 5:
            item.consumed_at = now
        db.commit()
        raise HTTPException(400, "Código inválido o vencido")
    item.consumed_at = now
    db.commit()
    return item

def discard_auth_code(db: Session, user: models.User, purpose: str, raw_code: str) -> None:
    """Invalidate a code that could not be delivered; never leave an unusable live code."""
    item = db.scalar(select(models.AuthCode).where(
        models.AuthCode.user_id == user.id,
        models.AuthCode.purpose == purpose,
        models.AuthCode.code_hash == auth_code_hash(raw_code, user.id, purpose),
        models.AuthCode.consumed_at.is_(None),
    ).with_for_update())
    if item:
        item.consumed_at = datetime.now(timezone.utc)
        db.commit()


def require_member(db: Session, circle_id: int, user_id: int):
    membership = db.scalar(select(models.Membership).where(models.Membership.circle_id==circle_id, models.Membership.user_id==user_id))
    if not membership: raise HTTPException(404, "Círculo no encontrado")
    return membership

@app.get("/health")
def health(): return {"status":"ok", "service":"lifetrack-api", "version": VERSION}

@app.get("/health/ready")
def health_ready(db: Session = Depends(get_db)):
    """Comprueba también la conexión a la base de datos (para orquestadores)."""
    try:
        db.execute(text("SELECT 1"))
    except Exception:
        raise HTTPException(503, "Base de datos no disponible")
    return {"status": "ready", "version": VERSION}

@app.post("/auth/register", response_model=schemas.TokenOut, status_code=201, dependencies=[Depends(auth_rate_limit)])
def register(data: schemas.RegisterIn, db: Session=Depends(get_db)):
    email=data.email.lower()
    if db.scalar(select(models.User).where(models.User.email==email)): raise HTTPException(409,"El correo ya está registrado")
    user=models.User(email=email, display_name=data.display_name.strip(), password_hash=passwords.hash(data.password))
    db.add(user); db.commit(); db.refresh(user)
    return token_pair(user.id, db)

@app.post("/auth/google", response_model=schemas.TokenOut, dependencies=[Depends(auth_rate_limit)])
def google_sign_in(data: schemas.GoogleSignInIn, db: Session = Depends(get_db)):
    """Validate a Google ID token; never link an existing password account implicitly."""
    if not settings.google_web_client_id:
        raise HTTPException(503, "El inicio con Google no está configurado en el servidor")
    try:
        claims = google_id_token.verify_oauth2_token(
            data.id_token, GoogleRequest(), audience=settings.google_web_client_id
        )
    except Exception:
        raise HTTPException(401, "La credencial de Google no es válida o ha vencido")
    subject = str(claims.get("sub", "")).strip()
    email = str(claims.get("email", "")).strip().lower()
    if not subject or not email or claims.get("email_verified") is not True:
        raise HTTPException(401, "Google no confirmó una identidad y correo verificados")
    identity = db.scalar(select(models.GoogleIdentity).where(models.GoogleIdentity.subject == subject))
    if identity:
        user = db.get(models.User, identity.user_id)
        if not user or not user.active:
            raise HTTPException(401, "La cuenta vinculada no está disponible")
        if user.email.lower() != email:
            raise HTTPException(401, "El correo de la identidad de Google cambió; vuelve a vincularla")
        return token_pair(user.id, db)
    existing = db.scalar(select(models.User).where(models.User.email == email))
    if existing:
        raise HTTPException(409, "Ya existe una cuenta con este correo. Inicia sesión con ella y vincula Google desde Cuenta.")
    display_name = str(claims.get("name") or email.split("@", 1)[0]).strip()[:80] or "Usuario"
    user = models.User(
        email=email, display_name=display_name,
        password_hash=passwords.hash(token_urlsafe(48)), email_verified=True,
    )
    db.add(user)
    db.flush()
    db.add(models.GoogleIdentity(user_id=user.id, subject=subject, email=email))
    db.commit()
    return token_pair(user.id, db)


@app.post("/auth/google/link", status_code=200, dependencies=[Depends(auth_rate_limit)])
def link_google_identity(
    data: schemas.GoogleSignInIn,
    db: Session = Depends(get_db),
    user: models.User = Depends(current_user),
):
    """Link Google only from an authenticated Life Track account with matching verified email."""
    if not settings.google_web_client_id:
        raise HTTPException(503, "El inicio con Google no está configurado en el servidor")
    try:
        claims = google_id_token.verify_oauth2_token(
            data.id_token, GoogleRequest(), audience=settings.google_web_client_id
        )
    except Exception:
        raise HTTPException(401, "La credencial de Google no es válida o ha vencido")
    subject = str(claims.get("sub", "")).strip()
    email = str(claims.get("email", "")).strip().lower()
    if not subject or claims.get("email_verified") is not True or email != user.email.lower():
        raise HTTPException(403, "La cuenta Google debe tener el mismo correo verificado que Life Track")
    by_subject = db.scalar(select(models.GoogleIdentity).where(models.GoogleIdentity.subject == subject))
    by_user = db.scalar(select(models.GoogleIdentity).where(models.GoogleIdentity.user_id == user.id))
    if by_subject and by_subject.user_id != user.id:
        raise HTTPException(409, "Esta cuenta Google ya está vinculada a otro usuario")
    if by_user and by_user.subject != subject:
        raise HTTPException(409, "La cuenta Life Track ya tiene otra identidad Google vinculada")
    if not by_user:
        db.add(models.GoogleIdentity(user_id=user.id, subject=subject, email=email))
        db.commit()
    return {"linked": True}


@app.post("/auth/login", response_model=schemas.TokenOut, dependencies=[Depends(auth_rate_limit)])
def login(data: schemas.LoginIn, db: Session=Depends(get_db)):
    user=db.scalar(select(models.User).where(models.User.email==data.email.lower()))
    if not user or not passwords.verify(data.password,user.password_hash): raise HTTPException(401,"Correo o contraseña incorrectos")
    return token_pair(user.id, db)

@app.post("/auth/refresh", dependencies=[Depends(auth_rate_limit)])
async def refresh(data: schemas.RefreshIn, db: Session = Depends(get_db)):
    candidate = db.scalar(select(models.RefreshSession).where(
        models.RefreshSession.token_hash == refresh_hash(data.refresh_token)
    ))
    if not candidate:
        raise HTTPException(401, "Sesión de renovación inválida o vencida")
    user_id, session_id = candidate.user_id, candidate.id
    async with _user_session_lock(user_id):
        session = db.scalar(select(models.RefreshSession).where(
            models.RefreshSession.id == session_id,
            models.RefreshSession.revoked_at.is_(None)
        ).with_for_update())
        now = datetime.now(timezone.utc)
        if not session or _as_utc(session.expires_at) <= now:
            raise HTTPException(401, "Sesión de renovación inválida o vencida")
        user = db.get(models.User, user_id)
        if not user or not user.active:
            raise HTTPException(401, "Cuenta no disponible")
        # Rotation revokes only this device/session and its realtime sockets.
        session.revoked_at = now
        db.commit()
        await hub.disconnect_session(user_id, session_id)
        return token_pair(user.id, db)

@app.post("/auth/logout", status_code=204, dependencies=[Depends(auth_rate_limit)])
async def logout(data: schemas.RefreshIn, db: Session = Depends(get_db)):
    candidate = db.scalar(select(models.RefreshSession).where(
        models.RefreshSession.token_hash == refresh_hash(data.refresh_token)
    ))
    if candidate:
        user_id, session_id = candidate.user_id, candidate.id
        async with _user_session_lock(user_id):
            session = db.scalar(select(models.RefreshSession).where(
                models.RefreshSession.id == session_id,
                models.RefreshSession.revoked_at.is_(None),
            ).with_for_update())
            if session:
                session.revoked_at = datetime.now(timezone.utc)
                db.execute(delete(models.SocketTicket).where(
                    models.SocketTicket.session_id == session_id,
                    models.SocketTicket.used_at.is_(None),
                ))
                db.commit()
                await hub.disconnect_session(user_id, session_id)
    return

@app.get("/users/me")
def me(user: models.User=Depends(current_user)):
    return {"id":user.id,"email":user.email,"display_name":user.display_name,"email_verified":user.email_verified}

@app.patch("/users/me")
def update_me(data: schemas.ProfileUpdateIn, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    user.display_name = data.display_name.strip()
    db.commit()
    return {"id":user.id,"email":user.email,"display_name":user.display_name}

@app.post("/users/me/password", status_code=204, dependencies=[Depends(auth_rate_limit)])
async def change_password(data: schemas.PasswordChangeIn, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    async with _user_session_lock(user.id):
        if not passwords.verify(data.current_password, user.password_hash):
            raise HTTPException(400, "La contraseña actual no es correcta")
        user.password_hash = passwords.hash(data.new_password)
        sessions = db.scalars(select(models.RefreshSession).where(
            models.RefreshSession.user_id == user.id,
            models.RefreshSession.revoked_at.is_(None)
        ).with_for_update()).all()
        now = datetime.now(timezone.utc)
        for session in sessions:
            session.revoked_at = now
        db.execute(delete(models.DeviceToken).where(models.DeviceToken.user_id == user.id))
        db.execute(delete(models.SocketTicket).where(
            models.SocketTicket.user_id == user.id,
            models.SocketTicket.used_at.is_(None),
        ))
        db.commit()
        await hub.disconnect_all_user(user.id)
    return

@app.post("/auth/email/verification/request", status_code=202, dependencies=[Depends(auth_rate_limit)])
async def request_email_verification(data: schemas.EmailCodeRequest, db: Session = Depends(get_db)):
    user = db.scalar(select(models.User).where(models.User.email == data.email.lower(), models.User.active == True))
    if user and not user.email_verified:
        code = issue_auth_code(db, user, "verify_email")
        delivered = await asyncio.to_thread(send_auth_code_email, user.email, code, "verify_email")
        if not delivered:
            discard_auth_code(db, user, "verify_email", code)
    # Respuesta uniforme: no revela si la cuenta existe.
    return {"message": "Si la cuenta requiere verificación, recibirás un correo."}

@app.post("/auth/email/verification/confirm", dependencies=[Depends(auth_rate_limit)])
def confirm_email_verification(data: schemas.EmailCodeConfirm, db: Session = Depends(get_db)):
    user = db.scalar(select(models.User).where(models.User.email == data.email.lower(), models.User.active == True))
    if not user:
        raise HTTPException(400, "Código inválido o vencido")
    consume_auth_code(db, user, "verify_email", data.code)
    user.email_verified = True
    db.commit()
    return {"verified": True}

@app.post("/auth/password/reset/request", status_code=202, dependencies=[Depends(auth_rate_limit)])
async def request_password_reset(data: schemas.EmailCodeRequest, db: Session = Depends(get_db)):
    user = db.scalar(select(models.User).where(models.User.email == data.email.lower(), models.User.active == True))
    if user:
        code = issue_auth_code(db, user, "reset_password")
        delivered = await asyncio.to_thread(send_auth_code_email, user.email, code, "reset_password")
        if not delivered:
            discard_auth_code(db, user, "reset_password", code)
    return {"message": "Si la cuenta existe, recibirás instrucciones por correo."}

@app.post("/auth/password/reset/confirm", status_code=204, dependencies=[Depends(auth_rate_limit)])
async def confirm_password_reset(data: schemas.PasswordResetConfirm, db: Session = Depends(get_db)):
    user = db.scalar(select(models.User).where(models.User.email == data.email.lower(), models.User.active == True))
    if not user:
        raise HTTPException(400, "Código inválido o vencido")
    async with _user_session_lock(user.id):
        consume_auth_code(db, user, "reset_password", data.code)
        user.password_hash = passwords.hash(data.new_password)
        now = datetime.now(timezone.utc)
        sessions = db.scalars(select(models.RefreshSession).where(
            models.RefreshSession.user_id == user.id, models.RefreshSession.revoked_at.is_(None)
        ).with_for_update()).all()
        for session in sessions:
            session.revoked_at = now
        db.execute(delete(models.DeviceToken).where(models.DeviceToken.user_id == user.id))
        db.execute(delete(models.SocketTicket).where(
            models.SocketTicket.user_id == user.id,
            models.SocketTicket.used_at.is_(None),
        ))
        db.commit()
        await hub.disconnect_all_user(user.id)
    return

@app.post("/devices/fcm-token", status_code=204)
def register_fcm_token(data: schemas.DeviceTokenIn, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    row = db.scalar(select(models.DeviceToken).where(models.DeviceToken.token == data.token))
    now = datetime.now(timezone.utc)
    if row:
        row.user_id = user.id; row.platform = data.platform; row.updated_at = now
    else:
        db.add(models.DeviceToken(user_id=user.id, token=data.token, platform=data.platform, created_at=now, updated_at=now))
    db.commit()
    return

@app.delete("/devices/fcm-token", status_code=204)
def unregister_fcm_token(data: schemas.DeviceTokenIn, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    db.execute(delete(models.DeviceToken).where(models.DeviceToken.user_id == user.id, models.DeviceToken.token == data.token))
    db.commit()
    return

@app.post("/circles", status_code=201, dependencies=[Depends(auth_rate_limit)])
def create_circle(data: schemas.CircleIn, db: Session=Depends(get_db), user: models.User=Depends(current_user)):
    circle=models.Circle(name=data.name.strip(),owner_id=user.id); db.add(circle); db.flush()
    db.add(models.Membership(circle_id=circle.id,user_id=user.id,role="owner",sharing_enabled=False)); db.commit(); db.refresh(circle)
    return {"id":circle.id,"name":circle.name,"role":"owner"}

@app.get("/circles")
def list_circles(db: Session=Depends(get_db), user: models.User=Depends(current_user)):
    rows=db.execute(select(models.Circle,models.Membership).join(models.Membership).where(models.Membership.user_id==user.id)).all()
    return [{"id":c.id,"name":c.name,"role":m.role,"sharing_enabled":m.sharing_enabled} for c,m in rows]

@app.post("/circles/{circle_id}/invites", dependencies=[Depends(auth_rate_limit)])
def create_invite(circle_id:int, db:Session=Depends(get_db), user:models.User=Depends(current_user)):
    member=require_member(db,circle_id,user.id)
    if member.role not in ("owner","admin"): raise HTTPException(403,"Solo administradores pueden invitar")
    # The raw capability is returned once; only its SHA-256 digest is persisted.
    code = token_urlsafe(24)
    invite=models.Invite(
        circle_id=circle_id,
        code=hashlib.sha256(code.encode("utf-8")).hexdigest(),
        expires_at=datetime.now(timezone.utc)+timedelta(days=7),
    )
    db.add(invite)
    db.commit()
    return {"code":code,"expires_at":invite.expires_at}

@app.post("/circles/join/{code}", dependencies=[Depends(auth_rate_limit)])
def join_circle(code: str, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    code_hash = hashlib.sha256(code.encode("utf-8")).hexdigest()
    # Read the invite only to discover its circle. The circle row is the shared
    # serialization point with delete_circle, including across API processes.
    invite_snapshot = db.scalar(select(models.Invite).where(
        models.Invite.code == code_hash,
        models.Invite.used.is_(False),
    ))
    if not invite_snapshot or _as_utc(invite_snapshot.expires_at) < datetime.now(timezone.utc):
        raise HTTPException(404, "Invitación inválida o vencida")

    circle_id = invite_snapshot.circle_id
    circle = db.scalar(select(models.Circle).where(
        models.Circle.id == circle_id
    ).with_for_update())
    if circle is None:
        raise HTTPException(404, "Invitación inválida o vencida")

    # Lock the invite only after the circle lock: deletion uses the same order,
    # preventing deadlocks and ensuring a stale invite cannot join a deleted circle.
    invite = db.scalar(select(models.Invite).where(
        models.Invite.id == invite_snapshot.id,
        models.Invite.code == code_hash,
        models.Invite.used.is_(False),
    ).with_for_update())
    if not invite or _as_utc(invite.expires_at) < datetime.now(timezone.utc):
        raise HTTPException(404, "Invitación inválida o vencida")

    existing = db.scalar(select(models.Membership).where(
        models.Membership.circle_id == circle_id,
        models.Membership.user_id == user.id,
    ))
    if existing is None:
        db.add(models.Membership(
            circle_id=circle_id,
            user_id=user.id,
            role="member",
            sharing_enabled=False,
        ))
    invite.used = True
    db.commit()
    return {"circle_id": circle_id, "joined": True}

@app.get("/circles/{circle_id}/members")
def circle_members(circle_id: int, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    require_member(db, circle_id, user.id)
    rows = db.execute(
        select(models.User, models.Membership)
        .join(models.Membership, models.Membership.user_id == models.User.id)
        .where(models.Membership.circle_id == circle_id)
        .order_by(models.User.display_name)
    ).all()
    return [{
        "user_id": member.id,
        "display_name": member.display_name,
        "role": membership.role,
        "sharing_enabled": membership.sharing_enabled
    } for member, membership in rows]

@app.delete("/circles/{circle_id}/members/{member_user_id}", status_code=204)
async def remove_circle_member(circle_id: int, member_user_id: int, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    actor = require_member(db, circle_id, user.id)
    if actor.role not in ("owner", "admin"):
        raise HTTPException(403, "No tienes permisos para administrar miembros")
    # Serialize membership revocation with WebSocket ticket validation and join.
    async with _user_session_lock(member_user_id):
        target = require_member(db, circle_id, member_user_id)
        if target.role == "owner":
            raise HTTPException(400, "Transfiere la propiedad antes de retirar al propietario")
        if actor.role != "owner" and target.role == "admin":
            raise HTTPException(403, "Solo el propietario puede retirar a otro administrador")
        db.delete(target)
        db.commit()
        await hub.disconnect_user(circle_id, member_user_id)
        await hub.broadcast(circle_id, {
            "type": "member_removed",
            "user_id": member_user_id,
            "circle_id": circle_id,
        })
    return

@app.delete("/circles/{circle_id}/leave", status_code=204)
async def leave_circle(circle_id: int, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    async with _user_session_lock(user.id):
        membership = require_member(db, circle_id, user.id)
        if membership.role == "owner":
            raise HTTPException(400, "El propietario debe transferir la propiedad o eliminar el círculo")
        db.delete(membership)
        db.commit()
        await hub.disconnect_user(circle_id, user.id)
        await hub.broadcast(circle_id, {
            "type": "member_left",
            "user_id": user.id,
            "circle_id": circle_id,
        })
    return

@app.post("/circles/{circle_id}/sharing")
async def set_sharing(circle_id:int, enabled:bool, db:Session=Depends(get_db), user:models.User=Depends(current_user)):
    async with _user_sharing_lock(user.id):
        m=require_member(db,circle_id,user.id)
        m.sharing_enabled=enabled
        db.commit()
        # Keep the lock through the event: no in-flight location can be sent
        # after clients have processed the revocation event.
        if not enabled:
            # Location history is retained for the owner, but this circle must no longer
            # expose the user's last known position. Connected clients remove the marker
            # immediately; REST already filters by sharing_enabled.
            await hub.broadcast(circle_id, {
                "type": "sharing_revoked",
                "user_id": user.id,
                "display_name": user.display_name,
                "circle_id": circle_id,
            })
        else:
            await hub.broadcast(circle_id, {
                "type": "sharing_enabled",
                "user_id": user.id,
                "display_name": user.display_name,
                "circle_id": circle_id,
            })
        return {"sharing_enabled":enabled}

@app.post("/locations")
async def publish_location(data:schemas.LocationIn, db:Session=Depends(get_db), user:models.User=Depends(current_user)):
    now = datetime.now(timezone.utc)
    recorded_at = _as_utc(data.recorded_at) if data.recorded_at else now
    retention_cutoff = now - timedelta(days=settings.location_retention_days)
    if recorded_at < retention_cutoff:
        # Enforce H-05 on every ingestion path, not only the offline /sync queue.
        # Old queued GPS must never be reintroduced through the direct endpoint.
        raise HTTPException(
            status_code=422,
            detail="Ubicación rechazada: excede la política de retención GPS de 90 días",
        )
    loc=models.Location(user_id=user.id, **data.model_dump(exclude={"recorded_at"}), recorded_at=recorded_at)
    async with _user_sharing_lock(user.id):
        memberships=db.scalars(select(models.Membership).where(
            models.Membership.user_id==user.id,
            models.Membership.sharing_enabled==True,
        )).all()
        if not memberships:
            raise HTTPException(403, "Activa voluntariamente la ubicación compartida en al menos un círculo")
        latest = db.scalar(select(models.Location).where(
            models.Location.user_id == user.id
        ).order_by(models.Location.recorded_at.desc(), models.Location.id.desc()).limit(1))
        is_latest = latest is None or _as_utc(recorded_at) >= _as_utc(latest.recorded_at)
        db.add(loc); db.commit(); db.refresh(loc)
        if is_latest:
            payload={"type":"location","user_id":user.id,"display_name":user.display_name,"latitude":data.latitude,"longitude":data.longitude,"accuracy_m":data.accuracy_m,"speed_kmh":data.speed_kmh,"activity":data.activity,"battery_pct":data.battery_pct,"recorded_at":loc.recorded_at.isoformat()}
            await asyncio.gather(
                *(hub.broadcast(membership.circle_id, payload) for membership in memberships),
                return_exceptions=True,
            )
        return {"stored":True,"id":loc.id}

@app.get("/circles/{circle_id}/members/locations")
def circle_locations(circle_id:int, db:Session=Depends(get_db), user:models.User=Depends(current_user)):
    require_member(db,circle_id,user.id)
    retention_cutoff = datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days)
    rows=db.execute(
        select(models.User,models.Location)
        .join(models.Location,models.Location.user_id==models.User.id)
        .join(models.Membership,models.Membership.user_id==models.User.id)
        .where(
            models.Membership.circle_id==circle_id,
            models.Membership.sharing_enabled==True,
            models.Location.recorded_at >= retention_cutoff,
        )
        .order_by(models.Location.recorded_at.desc())
    ).all()
    latest={}
    for u,l in rows:
        if u.id not in latest: latest[u.id]={"user_id":u.id,"display_name":u.display_name,"latitude":l.latitude,"longitude":l.longitude,"activity":l.activity,"speed_kmh":l.speed_kmh,"battery_pct":l.battery_pct,"recorded_at":l.recorded_at}
    return list(latest.values())

def _enqueue_sos_deliveries(db: Session, event: models.SosEvent) -> int:
    """Create recipient rows in the same transaction as the SOS event."""
    if event.circle_id is None:
        return 0
    recipient_ids = db.scalars(select(models.Membership.user_id).where(
        models.Membership.circle_id == event.circle_id,
        models.Membership.user_id != event.user_id
    )).all()
    for recipient_id in recipient_ids:
        db.add(models.SosNotificationDelivery(event_id=event.id, recipient_user_id=recipient_id))
    return len(recipient_ids)


async def _notify_sos_event(event: models.SosEvent, user: models.User):
    """Best-effort live update; durable FCM delivery is handled by the outbox."""
    if event.circle_id is None:
        return
    await hub.broadcast(event.circle_id, {
        "type":"sos","id":event.id,"user_id":user.id,"display_name":user.display_name,
        "circle_id":event.circle_id,"latitude":event.latitude,"longitude":event.longitude,
        "message":event.message,"status":event.status,"created_at":event.created_at.isoformat()
    })


def _process_sos_notification_outbox(limit: int = 100) -> int:
    """Claim due rows with a fencing token and persist only while still owner.

    PostgreSQL SKIP LOCKED prevents simultaneous initial claims. The UUID token
    fences a worker whose lease expires and is reclaimed while its provider call
    is still in flight. FCM remains at-least-once across provider-accept/DB-commit
    crashes; clients deduplicate notifications by event_id.
    """
    now = datetime.now(timezone.utc)
    lease_expired = now - timedelta(minutes=2)
    claimed: list[tuple[int, str]] = []
    with SessionLocal() as db:
        due = db.scalars(select(models.SosNotificationDelivery).where(
            (models.SosNotificationDelivery.status == "pending") |
            ((models.SosNotificationDelivery.status == "sent") &
             (models.SosNotificationDelivery.acknowledged_at.is_(None)) &
             (models.SosNotificationDelivery.attempts < 5)) |
            ((models.SosNotificationDelivery.status == "processing") &
             (models.SosNotificationDelivery.claimed_at.is_(None) |
              (models.SosNotificationDelivery.claimed_at <= lease_expired)))
        ).where(
            models.SosNotificationDelivery.next_attempt_at <= now
        ).order_by(models.SosNotificationDelivery.created_at.asc()).limit(limit)
         .with_for_update(skip_locked=True)).all()
        for row in due:
            claim_token = str(uuid4())
            row.status = "processing"
            row.claimed_at = now
            row.claim_token = claim_token
            claimed.append((row.id, claim_token))
        db.commit()

    accepted_count = 0
    for delivery_id, claim_token in claimed:
        with SessionLocal() as db:
            # Re-read with the fencing token: a reclaimed/ACKed/cancelled row
            # is no longer this worker's responsibility.
            delivery = db.scalar(select(models.SosNotificationDelivery).where(
                models.SosNotificationDelivery.id == delivery_id,
                models.SosNotificationDelivery.status == "processing",
                models.SosNotificationDelivery.claim_token == claim_token,
            ))
            if not delivery:
                continue
            event = db.get(models.SosEvent, delivery.event_id)
            sender = db.get(models.User, event.user_id) if event else None
            if not event or not sender or event.status != "active":
                db.execute(update(models.SosNotificationDelivery).where(
                    models.SosNotificationDelivery.id == delivery_id,
                    models.SosNotificationDelivery.claim_token == claim_token,
                ).values(status="cancelled", claimed_at=None, claim_token=None))
                db.commit()
                continue
            member_id = db.scalar(select(models.Membership.id).where(
                models.Membership.circle_id == event.circle_id,
                models.Membership.user_id == delivery.recipient_user_id
            )) if event.circle_id is not None else None
            if not member_id:
                db.execute(update(models.SosNotificationDelivery).where(
                    models.SosNotificationDelivery.id == delivery_id,
                    models.SosNotificationDelivery.claim_token == claim_token,
                ).values(status="cancelled", claimed_at=None, claim_token=None))
                db.commit()
                continue
            tokens = db.scalars(select(models.DeviceToken.token).where(
                models.DeviceToken.user_id == delivery.recipient_user_id
            )).all()
            if not tokens:
                db.execute(update(models.SosNotificationDelivery).where(
                    models.SosNotificationDelivery.id == delivery_id,
                    models.SosNotificationDelivery.claim_token == claim_token,
                ).values(status="pending", claimed_at=None, claim_token=None,
                          last_error="El familiar todavía no tiene un dispositivo registrado",
                          next_attempt_at=now + timedelta(minutes=5)))
                db.commit()
                continue
            try:
                sent, invalid_tokens = send_fcm(list(tokens), f"SOS de {sender.display_name}",
                    event.message or "Necesito ayuda", {"type":"sos", "event_id":str(event.id),
                    "circle_id":str(event.circle_id or ""), "user_id":str(sender.id),
                    "latitude":str(event.latitude if event.latitude is not None else ""),
                    "longitude":str(event.longitude if event.longitude is not None else "")})
            except Exception:
                log.exception("Excepción al enviar SOS event_id=%s recipient=%s", event.id, delivery.recipient_user_id)
                sent, invalid_tokens = 0, []

            # The provider call may outlive the lease. Do not let this stale
            # worker delete tokens or overwrite the newer owner's state.
            still_owner = db.scalar(select(models.SosNotificationDelivery.id).where(
                models.SosNotificationDelivery.id == delivery_id,
                models.SosNotificationDelivery.status == "processing",
                models.SosNotificationDelivery.claim_token == claim_token,
            ))
            if not still_owner:
                db.rollback()
                continue
            current_ack = db.scalar(select(models.SosNotificationDelivery.acknowledged_at).where(
                models.SosNotificationDelivery.id == delivery_id,
                models.SosNotificationDelivery.claim_token == claim_token,
            ))
            current_event_status = db.scalar(select(models.SosEvent.status).where(
                models.SosEvent.id == event.id
            ))
            if current_ack is not None:
                values = {"status": "acknowledged", "claimed_at": None, "claim_token": None}
            elif current_event_status != "active":
                values = {"status": "cancelled", "claimed_at": None, "claim_token": None}
            else:
                attempts = delivery.attempts + 1
                if sent > 0:
                    sent_at = datetime.now(timezone.utc)
                    values = {"status": "sent", "sent_at": sent_at,
                              "next_attempt_at": sent_at + timedelta(minutes=5),
                              "last_error": None, "attempts": attempts,
                              "claimed_at": None, "claim_token": None}
                else:
                    delay_minutes = min(60, 2 ** min(attempts, 6))
                    values = {"status": "pending",
                              "last_error": "FCM no confirmó la aceptación del mensaje",
                              "attempts": attempts,
                              "next_attempt_at": datetime.now(timezone.utc) + timedelta(minutes=delay_minutes),
                              "claimed_at": None, "claim_token": None}
            # Conditional UPDATE is the final fencing boundary. A concurrent
            # ACK, cancellation, or lease takeover makes rowcount zero.
            result = db.execute(update(models.SosNotificationDelivery).where(
                models.SosNotificationDelivery.id == delivery_id,
                models.SosNotificationDelivery.status == "processing",
                models.SosNotificationDelivery.claim_token == claim_token,
            ).values(**values))
            if result.rowcount != 1:
                db.rollback()
                continue
            if invalid_tokens:
                db.execute(delete(models.DeviceToken).where(models.DeviceToken.token.in_(invalid_tokens)))
            if sent > 0 and values.get("status") == "sent":
                accepted_count += 1
            db.commit()
    return accepted_count

@app.post("/sos", status_code=201)
async def send_sos(data:schemas.SosIn, db:Session=Depends(get_db), user:models.User=Depends(current_user)):
    if data.circle_id is not None: require_member(db,data.circle_id,user.id)
    enforce_sos_rate_limit(user.id)
    event=models.SosEvent(user_id=user.id,**data.model_dump()); db.add(event); db.flush()
    recipient_count = _enqueue_sos_deliveries(db, event)
    db.commit(); db.refresh(event)
    await _notify_sos_event(event, user)
    return {"id":event.id,"status":event.status,"created_at":event.created_at,
            "notification_recipients":recipient_count}

@app.patch("/sos/{event_id}")
async def resolve_sos(event_id: int, data: schemas.SosResolveIn, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    event = db.get(models.SosEvent, event_id)
    if not event:
        raise HTTPException(404, "Emergencia no encontrada")
    if event.user_id != user.id:
        if event.circle_id is None:
            raise HTTPException(404, "Emergencia no encontrada")
        actor_membership = require_member(db, event.circle_id, user.id)
        if data.status == "cancelled":
            raise HTTPException(403, "Solo quien envió la alerta puede cancelarla")
        if actor_membership.role not in ("owner", "admin"):
            raise HTTPException(403, "Solo quien envió la alerta o un administrador puede resolverla")
    event.status = data.status
    if data.status in ("resolved", "cancelled"):
        db.execute(update(models.SosNotificationDelivery).where(
            models.SosNotificationDelivery.event_id == event.id,
            models.SosNotificationDelivery.status.in_(("pending", "processing"))
        ).values(status="cancelled", claimed_at=None, claim_token=None))
    db.commit()
    payload = {"type":"sos_update","id":event.id,"status":event.status,"updated_by":user.id}
    if event.circle_id is not None:
        await hub.broadcast(event.circle_id, payload)
    return {"id":event.id,"status":event.status}

@app.delete("/circles/{circle_id}", status_code=204)
async def delete_circle(circle_id: int, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    membership = require_member(db, circle_id, user.id)
    if membership.role != "owner":
        raise HTTPException(403, "Solo el propietario puede eliminar el círculo")

    # Match join_circle's database lock before taking the membership snapshot.
    # This makes the snapshot complete: a concurrent join either commits first
    # and appears below, or observes the deleted circle and is rejected.
    circle = db.scalar(select(models.Circle).where(
        models.Circle.id == circle_id
    ).with_for_update())
    if circle is None:
        raise HTTPException(404, "Círculo no encontrado")

    member_ids = db.scalars(select(models.Membership.user_id).where(
        models.Membership.circle_id == circle_id
    ).order_by(models.Membership.user_id)).all()
    # Acquire in stable order to avoid deadlocks while excluding concurrent socket joins.
    locks = [_user_session_lock(member_id) for member_id in member_ids]
    for lock in locks:
        await lock.acquire()
    try:
        # Recheck ownership after waiting for any in-flight membership operation.
        membership = require_member(db, circle_id, user.id)
        if membership.role != "owner":
            raise HTTPException(403, "Solo el propietario puede eliminar el círculo")
        _delete_circle_rows(db, circle_id)
        db.commit()
        await hub.broadcast(circle_id, {"type": "circle_deleted", "circle_id": circle_id})
        await hub.disconnect_circle(circle_id)
    finally:
        for lock in reversed(locks):
            lock.release()
    return

def _delete_circle_rows(db: Session, circle_id: int):
    db.execute(delete(models.SosEvent).where(models.SosEvent.circle_id == circle_id))
    db.execute(delete(models.SocketTicket).where(models.SocketTicket.circle_id == circle_id))
    db.execute(delete(models.Invite).where(models.Invite.circle_id == circle_id))
    db.execute(delete(models.Membership).where(models.Membership.circle_id == circle_id))
    db.execute(delete(models.Circle).where(models.Circle.id == circle_id))

@app.get("/users/me/export")
def export_my_data(db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    """Exportación de los datos propios (hasta 50 000 ubicaciones más recientes)."""
    memberships = db.scalars(select(models.Membership).where(models.Membership.user_id == user.id)).all()
    trips = db.scalars(select(models.TripSummary).where(models.TripSummary.user_id == user.id)
                       .order_by(models.TripSummary.start_time_ms.desc())).all()
    retention_cutoff = (
        datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days)
        if settings.location_retention_days > 0 else None
    )
    retention_cutoff_ms = int(retention_cutoff.timestamp() * 1000) if retention_cutoff else None
    location_query = select(models.Location).where(models.Location.user_id == user.id)
    if retention_cutoff is not None:
        location_query = location_query.where(models.Location.recorded_at >= retention_cutoff)
    locations = db.scalars(
        location_query.order_by(models.Location.recorded_at.desc()).limit(50_000)
    ).all()
    sos = db.scalars(select(models.SosEvent).where(models.SosEvent.user_id == user.id)).all()
    route_query = select(models.TripRoutePoint).join(
        models.TripSummary,
        (models.TripSummary.user_id == models.TripRoutePoint.user_id)
        & (models.TripSummary.client_trip_id == models.TripRoutePoint.client_trip_id),
    ).where(
        models.TripRoutePoint.user_id == user.id,
        models.TripSummary.user_id == user.id,
    )
    if retention_cutoff_ms is not None:
        route_query = route_query.where(
            models.TripSummary.start_time_ms >= retention_cutoff_ms,
            models.TripRoutePoint.recorded_at_ms >= retention_cutoff_ms,
        )
    route_points = db.scalars(
        route_query.order_by(models.TripRoutePoint.client_trip_id, models.TripRoutePoint.sequence)
    ).all()
    route_points_by_trip: dict[str, list[dict]] = {}
    for point in route_points:
        route_points_by_trip.setdefault(point.client_trip_id, []).append({
            "point_id": point.point_id, "sequence": point.sequence,
            "recorded_at_ms": point.recorded_at_ms, "latitude": point.latitude,
            "longitude": point.longitude, "accuracy_m": point.accuracy_m,
            "speed_kmh": point.speed_kmh, "activity": point.activity,
        })
    return {
        "profile": {"id": user.id, "email": user.email, "display_name": user.display_name, "created_at": user.created_at},
        "circles": [{"circle_id": m.circle_id, "role": m.role, "sharing_enabled": m.sharing_enabled} for m in memberships],
        "trips": [{"client_trip_id": t.client_trip_id, "start_time_ms": t.start_time_ms, "end_time_ms": t.end_time_ms,
                   "distance_meters": t.distance_meters, "duration_seconds": t.duration_seconds,
                   "average_speed_kmh": t.average_speed_kmh, "max_speed_kmh": t.max_speed_kmh,
                   "start_latitude": (None if retention_cutoff_ms is not None and t.start_time_ms < retention_cutoff_ms else t.start_latitude),
                   "start_longitude": (None if retention_cutoff_ms is not None and t.start_time_ms < retention_cutoff_ms else t.start_longitude),
                   "end_latitude": (None if retention_cutoff_ms is not None and t.start_time_ms < retention_cutoff_ms else t.end_latitude),
                   "end_longitude": (None if retention_cutoff_ms is not None and t.start_time_ms < retention_cutoff_ms else t.end_longitude),
                   "route_points": route_points_by_trip.get(t.client_trip_id, [])} for t in trips],
        "locations": [{"latitude": l.latitude, "longitude": l.longitude, "accuracy_m": l.accuracy_m,
                       "speed_kmh": l.speed_kmh, "activity": l.activity, "battery_pct": l.battery_pct,
                       "recorded_at": l.recorded_at} for l in locations],
        "sos_events": [{"id": e.id, "circle_id": e.circle_id, "message": e.message, "status": e.status,
                        "created_at": e.created_at} for e in sos],
    }

@app.post("/users/me/delete", status_code=204, dependencies=[Depends(auth_rate_limit)])
async def delete_my_account(data: schemas.PasswordConfirmIn, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    """Elimina la cuenta y todos sus datos. Exige la contraseña y no ser propietario de círculos."""
    async with _user_session_lock(user.id):
        if not passwords.verify(data.password, user.password_hash):
            raise HTTPException(400, "La contraseña no es correcta")
        owned = db.scalar(select(models.Membership.id).where(models.Membership.user_id == user.id,
                                                             models.Membership.role == "owner").limit(1))
        if owned:
            raise HTTPException(409, "Elimina o transfiere los círculos de los que eres propietario antes de borrar la cuenta")
        circle_ids = db.scalars(select(models.Membership.circle_id).where(models.Membership.user_id == user.id)).all()
        user_id = user.id
        for model in (models.RefreshSession, models.DeviceToken, models.AuthCode, models.SocketTicket, models.SyncOperation, models.TripRoutePoint,
                      models.TripSummary, models.Location, models.SosEvent, models.Membership):
            db.execute(delete(model).where(model.user_id == user_id))
        db.execute(delete(models.User).where(models.User.id == user_id))
        db.commit()
        for circle_id in circle_ids:
            await hub.disconnect_user(circle_id, user_id)
            await hub.broadcast(circle_id, {"type": "member_left", "user_id": user_id, "circle_id": circle_id})
    return

@app.get("/trips/me")
def list_my_trips(db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    trips = db.scalars(
        select(models.TripSummary)
        .where(models.TripSummary.user_id == user.id)
        .order_by(models.TripSummary.start_time_ms.desc())
        .limit(200)
    ).all()
    retention_cutoff_ms = int(
        (datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days)).timestamp() * 1000
    ) if settings.location_retention_days > 0 else None
    result = []
    for trip in trips:
        # Historical trip metrics remain available, but precise endpoints expire
        # with GPS retention even when the asynchronous purge has not run yet.
        coordinates_expired = (
            retention_cutoff_ms is not None and trip.start_time_ms < retention_cutoff_ms
        )
        result.append({
            "id": trip.id,
            "client_trip_id": trip.client_trip_id,
            "start_time_ms": trip.start_time_ms,
            "end_time_ms": trip.end_time_ms,
            "distance_meters": trip.distance_meters,
            "duration_seconds": trip.duration_seconds,
            "average_speed_kmh": trip.average_speed_kmh,
            "max_speed_kmh": trip.max_speed_kmh,
            "start_latitude": None if coordinates_expired else trip.start_latitude,
            "start_longitude": None if coordinates_expired else trip.start_longitude,
            "end_latitude": None if coordinates_expired else trip.end_latitude,
            "end_longitude": None if coordinates_expired else trip.end_longitude,
            "created_at": trip.created_at,
        })
    return result

@app.post("/sos/{event_id}/ack", status_code=200)
def acknowledge_sos(event_id: int, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    event = db.get(models.SosEvent, event_id)
    if not event or event.circle_id is None:
        raise HTTPException(404, "Emergencia no encontrada")
    require_member(db, event.circle_id, user.id)
    delivery = db.scalar(select(models.SosNotificationDelivery).where(
        models.SosNotificationDelivery.event_id == event_id,
        models.SosNotificationDelivery.recipient_user_id == user.id
    ))
    if not delivery:
        raise HTTPException(403, "No eres destinatario de esta alerta")
    if delivery.acknowledged_at is None:
        delivery.acknowledged_at = datetime.now(timezone.utc)
        delivery.status = "acknowledged"
        delivery.claimed_at = None
        delivery.claim_token = None
        db.commit()
    return {"event_id":event_id,"status":"acknowledged","acknowledged_at":delivery.acknowledged_at}


@app.get("/sos")
def list_sos(circle_id: int, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    require_member(db, circle_id, user.id)
    rows = db.execute(
        select(models.SosEvent, models.User.display_name)
        .join(models.User, models.User.id == models.SosEvent.user_id, isouter=True)
        .where(models.SosEvent.circle_id == circle_id)
        .order_by(models.SosEvent.created_at.desc())
        .limit(100)
    ).all()
    result = []
    for event, name in rows:
        deliveries = db.scalars(select(models.SosNotificationDelivery).where(
            models.SosNotificationDelivery.event_id == event.id)).all()
        result.append({"id":event.id,"user_id":event.user_id,"display_name":name or "Integrante",
            "latitude":event.latitude,"longitude":event.longitude,"message":event.message,
            "status":event.status,"created_at":event.created_at,
            "notification_recipients":len(deliveries),
            "notifications_sent":sum(1 for d in deliveries if d.sent_at is not None),
            "notifications_acknowledged":sum(1 for d in deliveries if d.acknowledged_at is not None)})
    return result

@app.post("/sync")
async def sync(data: schemas.SyncIn, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    accepted, rejected = [], []
    location_sync_saved = False
    for raw in data.operations:
        try:
            op = schemas.SyncOperationIn.model_validate(raw)
        except Exception:
            rejected.append({"operation_id": raw.get("operation_id") if isinstance(raw, dict) else None,
                             "reason": "Operación inválida; requiere operation_id, type y payload"})
            continue

        existing = db.scalar(select(models.SyncOperation).where(
            models.SyncOperation.user_id == user.id,
            models.SyncOperation.operation_id == op.operation_id
        ))
        if existing:
            accepted.append({"operation_id": op.operation_id, "duplicate": True})
            continue

        if op.type == "location":
            # Serialize offline GPS ingestion with sharing changes. Consent must
            # still be active at the moment the location and idempotency record
            # are committed, not merely when a stale pre-lock snapshot was read.
            async with _user_sharing_lock(user.id):
                sharing = db.scalar(select(models.Membership.id).where(
                    models.Membership.user_id == user.id,
                    models.Membership.sharing_enabled == True
                ).limit(1))
                if not sharing:
                    rejected.append({"operation_id": op.operation_id, "reason": "La ubicación compartida no está activada"})
                    continue
                try:
                    loc_data = schemas.LocationIn.model_validate(op.payload)
                    recorded_at = loc_data.recorded_at or datetime.now(timezone.utc)
                    if settings.location_retention_days > 0 and _as_utc(recorded_at) < datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days):
                        rejected.append({"operation_id": op.operation_id, "reason": "La ubicación superó el periodo de retención y no puede volver a sincronizarse"})
                        continue
                    loc = models.Location(user_id=user.id, **loc_data.model_dump(exclude={"recorded_at"}), recorded_at=recorded_at)
                    db.add(loc)
                    db.add(models.SyncOperation(
                        user_id=user.id, operation_id=op.operation_id,
                        operation_type=op.type, result_json="{}"
                    ))
                    try:
                        db.commit()
                    except Exception:
                        db.rollback()
                        duplicate = db.scalar(select(models.SyncOperation).where(
                            models.SyncOperation.user_id == user.id,
                            models.SyncOperation.operation_id == op.operation_id
                        ))
                        if duplicate:
                            accepted.append({"operation_id": op.operation_id, "duplicate": True})
                        else:
                            rejected.append({"operation_id": op.operation_id, "retryable": True, "reason": "No se pudo guardar; reintenta"})
                        continue
                    accepted.append({"operation_id": op.operation_id, "duplicate": False})
                    location_sync_saved = True
                except Exception:
                    db.rollback()
                    rejected.append({"operation_id": op.operation_id, "reason": "Datos de ubicación inválidos"})
            continue

        sos_event = None
        if op.type == "trip_summary":

            try:
                trip_data = schemas.TripSummaryPayload.model_validate(op.payload)
                duplicate_trip = db.scalar(select(models.TripSummary).where(
                    models.TripSummary.user_id == user.id,
                    models.TripSummary.client_trip_id == trip_data.client_trip_id
                ))
                if not duplicate_trip:
                    trip_values = trip_data.model_dump()
                    if settings.location_retention_days > 0 and trip_data.start_time_ms < int((datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days)).timestamp() * 1000):
                        trip_values.update(start_latitude=None, start_longitude=None, end_latitude=None, end_longitude=None)
                    db.add(models.TripSummary(user_id=user.id, **trip_values))
            except Exception:
                db.rollback()
                rejected.append({"operation_id": op.operation_id, "reason": "Resumen de viaje inválido"})
                continue
        elif op.type == "route_points":
            try:
                batch_data = schemas.TripRouteBatchPayload.model_validate(op.payload)
                trip = db.scalar(select(models.TripSummary).where(
                    models.TripSummary.user_id == user.id,
                    models.TripSummary.client_trip_id == batch_data.client_trip_id
                ))
                if not trip:
                    # Dependencia aún no satisfecha: el cliente debe reintentar, no descartar.
                    rejected.append({"operation_id": op.operation_id, "retryable": True,
                                     "reason": "El resumen del viaje debe sincronizarse antes de la ruta"})
                    continue
                retention_cutoff_ms = int((datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days)).timestamp() * 1000) if settings.location_retention_days > 0 else 0
                if settings.location_retention_days > 0 and trip.start_time_ms < retention_cutoff_ms:
                    rejected.append({"operation_id": op.operation_id, "retryable": False, "reason": "El periodo de retención de este recorrido venció; las estadísticas se conservan sin ruta GPS"})
                    continue
                if settings.location_retention_days > 0 and any(point.recorded_at_ms < retention_cutoff_ms for point in batch_data.points):
                    rejected.append({"operation_id": op.operation_id, "retryable": False, "reason": "El lote contiene puntos GPS vencidos"})
                    continue
                existing_ids = set(db.scalars(select(models.TripRoutePoint.point_id).where(
                    models.TripRoutePoint.user_id == user.id,
                    models.TripRoutePoint.client_trip_id == batch_data.client_trip_id
                )).all())
                for point in batch_data.points:
                    if point.point_id in existing_ids:
                        continue
                    db.add(models.TripRoutePoint(
                        user_id=user.id, client_trip_id=batch_data.client_trip_id,
                        **point.model_dump()
                    ))
                    # Also deduplicate within this incoming batch, not only
                    # against rows already persisted in previous batches.
                    existing_ids.add(point.point_id)
            except Exception:
                db.rollback()
                rejected.append({"operation_id": op.operation_id, "reason": "Puntos de ruta inválidos"})
                continue

        elif op.type == "sos":
            try:
                enforce_sos_rate_limit(user.id)
            except HTTPException as exc:
                rejected.append({"operation_id": op.operation_id, "reason": str(exc.detail), "retryable": True})
                continue
            try:
                sos_data = schemas.SosSyncPayload.model_validate(op.payload)
                if sos_data.circle_id is not None:
                    require_member(db, sos_data.circle_id, user.id)
                sos_event = models.SosEvent(user_id=user.id, **sos_data.model_dump())
                db.add(sos_event)
            except HTTPException as exc:
                db.rollback()
                rejected.append({"operation_id": op.operation_id, "reason": str(exc.detail)})
                continue
            except Exception:
                db.rollback()
                rejected.append({"operation_id": op.operation_id, "reason": "Datos SOS inválidos"})
                continue

        db.add(models.SyncOperation(user_id=user.id, operation_id=op.operation_id,
                                    operation_type=op.type, result_json="{}"))
        if sos_event is not None:
            db.flush()
            _enqueue_sos_deliveries(db, sos_event)
        try:
            db.commit()
        except Exception:
            db.rollback()
            # A concurrent retry may have inserted the same operation.
            duplicate = db.scalar(select(models.SyncOperation).where(
                models.SyncOperation.user_id == user.id,
                models.SyncOperation.operation_id == op.operation_id
            ))
            if duplicate:
                accepted.append({"operation_id": op.operation_id, "duplicate": True})
            else:
                rejected.append({"operation_id": op.operation_id, "retryable": True, "reason": "No se pudo guardar; reintenta"})
            continue
        accepted.append({"operation_id": op.operation_id, "duplicate": False})
        if sos_event is not None:
            db.refresh(sos_event)
            await _notify_sos_event(sos_event, user)

    if location_sync_saved:
        # Notify once per offline batch, using only the latest fix. Old queued
        # points must never move a live marker backwards.
        async with _user_sharing_lock(user.id):
            memberships = db.scalars(select(models.Membership).where(
                models.Membership.user_id == user.id,
                models.Membership.sharing_enabled == True,
            )).all()
            latest = db.scalar(select(models.Location).where(
                models.Location.user_id == user.id
            ).order_by(models.Location.recorded_at.desc(), models.Location.id.desc()).limit(1))
            if memberships and latest is not None:
                freshness_cutoff = datetime.now(timezone.utc) - timedelta(minutes=10)
                if _as_utc(latest.recorded_at) >= freshness_cutoff:
                    payload = {
                        "type": "location", "user_id": user.id, "display_name": user.display_name,
                        "latitude": latest.latitude, "longitude": latest.longitude,
                        "accuracy_m": latest.accuracy_m, "speed_kmh": latest.speed_kmh,
                        "activity": latest.activity, "battery_pct": latest.battery_pct,
                        "recorded_at": latest.recorded_at.isoformat(),
                    }
                    await asyncio.gather(
                        *(hub.broadcast(m.circle_id, payload) for m in memberships),
                        return_exceptions=True,
                    )
    return {"accepted": accepted, "rejected": rejected}


@app.get("/trips/{client_trip_id}/route")
def list_my_trip_route(client_trip_id: str, db: Session = Depends(get_db), user: models.User = Depends(current_user)):
    trip = db.scalar(select(models.TripSummary).where(
        models.TripSummary.user_id == user.id,
        models.TripSummary.client_trip_id == client_trip_id
    ))
    if not trip:
        raise HTTPException(404, "Viaje no encontrado")
    if settings.location_retention_days > 0 and trip.start_time_ms < int((datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days)).timestamp() * 1000):
        return []
    route_query = select(models.TripRoutePoint).where(
        models.TripRoutePoint.user_id == user.id,
        models.TripRoutePoint.client_trip_id == client_trip_id,
    )
    if settings.location_retention_days > 0:
        cutoff_ms = int(
            (datetime.now(timezone.utc) - timedelta(days=settings.location_retention_days)).timestamp() * 1000
        )
        route_query = route_query.where(models.TripRoutePoint.recorded_at_ms >= cutoff_ms)
    points = db.scalars(route_query.order_by(models.TripRoutePoint.sequence.asc())).all()
    return [{
        "point_id": p.point_id, "sequence": p.sequence, "recorded_at_ms": p.recorded_at_ms,
        "latitude": p.latitude, "longitude": p.longitude, "accuracy_m": p.accuracy_m,
        "speed_kmh": p.speed_kmh, "activity": p.activity
    } for p in points]


@app.post("/ws/tickets", dependencies=[Depends(auth_rate_limit)])
def create_socket_ticket(circle_id: int, db: Session = Depends(get_db), user: models.User = Depends(current_user), session_id: int = Depends(current_session_id)):
    """Issue a short-lived, single-use ticket bound to the authenticated session."""
    require_member(db, circle_id, user.id)
    active_session = db.scalar(select(models.RefreshSession).where(
        models.RefreshSession.id == session_id,
        models.RefreshSession.user_id == user.id,
        models.RefreshSession.revoked_at.is_(None),
    ))
    if not active_session or _as_utc(active_session.expires_at) <= datetime.now(timezone.utc):
        raise HTTPException(401, "Sesión inválida o vencida")
    raw_ticket = token_urlsafe(32)
    expires_at = datetime.now(timezone.utc) + timedelta(seconds=60)
    db.add(models.SocketTicket(
        user_id=user.id,
        session_id=session_id,
        circle_id=circle_id,
        ticket_hash=refresh_hash(raw_ticket),
        expires_at=expires_at,
    ))
    db.commit()
    return {"ticket": raw_ticket, "expires_in": 60, "expires_at": expires_at.isoformat()}


@app.websocket("/ws/circles/{circle_id}")
async def circle_socket(ws: WebSocket, circle_id: int, ticket: str):
    # Reject abusive/invalid handshakes before querying the ticket table.
    client_ip = ws.client.host if ws.client else "desconocido"
    if not allow_websocket_handshake(client_ip):
        await ws.close(code=1008, reason="Demasiados intentos de conexión")
        return

    # Ticket consumption, session validation and socket registration share the
    # same per-user lock as revocation, preventing a post-revocation join race.
    with SessionLocal() as lookup_db:
        candidate = lookup_db.scalar(select(models.SocketTicket).where(
            models.SocketTicket.ticket_hash == refresh_hash(ticket),
            models.SocketTicket.circle_id == circle_id,
            models.SocketTicket.used_at.is_(None),
        ))
        if not candidate or candidate.session_id is None:
            await ws.close(code=1008)
            return
        user_id, session_id = candidate.user_id, candidate.session_id
    async with _user_session_lock(user_id):
        with SessionLocal() as db:
            row = db.scalar(select(models.SocketTicket).where(
                models.SocketTicket.ticket_hash == refresh_hash(ticket),
                models.SocketTicket.circle_id == circle_id,
                models.SocketTicket.user_id == user_id,
                models.SocketTicket.session_id == session_id,
                models.SocketTicket.used_at.is_(None),
            ).with_for_update())
            now = datetime.now(timezone.utc)
            session = db.scalar(select(models.RefreshSession).where(
                models.RefreshSession.id == session_id,
                models.RefreshSession.user_id == user_id,
                models.RefreshSession.revoked_at.is_(None),
            ))
            if (not row or _as_utc(row.expires_at) <= now or not session
                    or _as_utc(session.expires_at) <= now):
                await ws.close(code=1008)
                return
            try:
                require_member(db, circle_id, user_id)
            except HTTPException:
                await ws.close(code=1008)
                return
            row.used_at = now
            db.commit()
        if not await hub.join(circle_id, ws, user_id, session_id):
            return
    try:
        while True:
            # The Android client sends an application heartbeat every 25 seconds.
            # A silent/dead connection is removed after 75 seconds.
            message = await asyncio.wait_for(ws.receive_text(), timeout=75.0)
            if message == "{\"type\":\"ping\"}":
                if not await hub.send_to(circle_id, ws, {"type": "pong"}):
                    break
    except (WebSocketDisconnect, asyncio.TimeoutError):
        await hub.leave(circle_id, ws)
