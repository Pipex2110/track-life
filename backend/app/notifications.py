"""Optional transactional email and Firebase Cloud Messaging adapters."""
import logging
import smtplib
from datetime import timedelta
from email.message import EmailMessage
from pathlib import Path
from threading import Lock

from .config import settings

log = logging.getLogger("lifetrack.notifications")
_firebase_lock = Lock()
_firebase_app = None

def email_configured() -> bool:
    return bool(settings.smtp_host and settings.smtp_from_email)

def send_auth_code_email(recipient: str, code: str, purpose: str) -> bool:
    if not email_configured():
        log.warning("SMTP no configurado; no se envió correo de autenticación")
        return False
    subject = "Verifica tu correo de Life Track" if purpose == "verify_email" else "Recupera tu contraseña de Life Track"
    action = "verificar tu dirección de correo" if purpose == "verify_email" else "restablecer tu contraseña"
    msg = EmailMessage()
    msg["Subject"] = subject
    msg["From"] = f"{settings.smtp_from_name} <{settings.smtp_from_email}>"
    msg["To"] = recipient
    msg.set_content(f"Usa este código para {action}: {code}\n\nCaduca en {settings.auth_code_minutes} minutos. Si no solicitaste esta acción, ignora este mensaje.")
    try:
        with smtplib.SMTP(settings.smtp_host, settings.smtp_port, timeout=15) as smtp:
            smtp.ehlo()
            if settings.smtp_starttls:
                smtp.starttls(); smtp.ehlo()
            if settings.smtp_username:
                smtp.login(settings.smtp_username, settings.smtp_password or "")
            smtp.send_message(msg)
        return True
    except Exception:
        log.exception("No se pudo enviar correo transaccional")
        return False

def _firebase():
    global _firebase_app
    if not settings.firebase_service_account_path:
        return None
    with _firebase_lock:
        if _firebase_app is not None:
            return _firebase_app
        try:
            import firebase_admin
            from firebase_admin import credentials
            path = Path(settings.firebase_service_account_path)
            if not path.is_file():
                log.error("No existe el archivo de credenciales FCM configurado")
                return None
            _firebase_app = firebase_admin.initialize_app(credentials.Certificate(str(path)))
            return _firebase_app
        except Exception:
            log.exception("Firebase Admin no pudo inicializarse")
            return None

def send_fcm(tokens: list[str], title: str, body: str, data: dict[str, str]) -> tuple[int, list[str]]:
    if not tokens or _firebase() is None:
        return 0, []
    try:
        from firebase_admin import messaging
        sent = 0
        invalid_tokens: list[str] = []
        # FCM multicast admite como máximo 500 tokens por solicitud.
        for offset in range(0, len(tokens), 500):
            batch = tokens[offset:offset + 500]
            # Data-only message: LifeTrackMessagingService can process the SOS
            # consistently when the app is foreground, background or terminated.
            # Android will not create a second automatic notification for us.
            payload = dict(data)
            payload["title"] = title
            payload["body"] = body
            response = messaging.send_each_for_multicast(messaging.MulticastMessage(
                tokens=batch, data=payload,
                android=messaging.AndroidConfig(priority="high", ttl=timedelta(minutes=5)),
            ))
            sent += response.success_count
            for token, result in zip(batch, response.responses):
                if not result.success:
                    code = getattr(result.exception, "code", None)
                    if code in {"UNREGISTERED", "NOT_FOUND"}:
                        invalid_tokens.append(token)
        return sent, invalid_tokens
    except Exception:
        log.exception("Falló el envío FCM")
        return 0, []
