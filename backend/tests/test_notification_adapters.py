"""Contract tests for the SMTP and Firebase Cloud Messaging adapters.

These tests exercise the provider boundary without sending real email or push
notifications and without requiring production credentials.
"""
from types import SimpleNamespace

from app import notifications


class FakeSMTP:
    def __init__(self, host, port, timeout):
        self.host = host
        self.port = port
        self.timeout = timeout
        self.calls = []
        self.message = None

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc, tb):
        return False

    def ehlo(self):
        self.calls.append(("ehlo",))

    def starttls(self):
        self.calls.append(("starttls",))

    def login(self, username, password):
        self.calls.append(("login", username, password))

    def send_message(self, message):
        self.message = message
        self.calls.append(("send_message",))


def _configure_smtp(monkeypatch, *, starttls=True, username="mailer", password="secret"):
    monkeypatch.setattr(notifications.settings, "smtp_host", "smtp.test.invalid")
    monkeypatch.setattr(notifications.settings, "smtp_port", 587)
    monkeypatch.setattr(notifications.settings, "smtp_from_email", "noreply@example.test")
    monkeypatch.setattr(notifications.settings, "smtp_from_name", "Life Track Test")
    monkeypatch.setattr(notifications.settings, "smtp_starttls", starttls)
    monkeypatch.setattr(notifications.settings, "smtp_username", username)
    monkeypatch.setattr(notifications.settings, "smtp_password", password)
    monkeypatch.setattr(notifications.settings, "auth_code_minutes", 15)


def test_smtp_adapter_sends_verification_message_with_tls_and_auth(monkeypatch):
    _configure_smtp(monkeypatch)
    instances = []

    def smtp_factory(host, port, timeout):
        instance = FakeSMTP(host, port, timeout)
        instances.append(instance)
        return instance

    monkeypatch.setattr(notifications.smtplib, "SMTP", smtp_factory)

    assert notifications.send_auth_code_email(
        "person@example.test", "123456", "verify_email"
    ) is True

    smtp = instances[0]
    assert (smtp.host, smtp.port, smtp.timeout) == ("smtp.test.invalid", 587, 15)
    assert ("starttls",) in smtp.calls
    assert ("login", "mailer", "secret") in smtp.calls
    assert smtp.message["To"] == "person@example.test"
    assert "Verifica tu correo" in smtp.message["Subject"]
    body = smtp.message.get_content()
    assert "123456" in body
    assert "15 minutos" in body


def test_smtp_adapter_supports_provider_without_tls_or_auth(monkeypatch):
    _configure_smtp(monkeypatch, starttls=False, username=None, password=None)
    smtp = FakeSMTP("smtp.test.invalid", 587, 15)
    monkeypatch.setattr(notifications.smtplib, "SMTP", lambda *args, **kwargs: smtp)

    assert notifications.send_auth_code_email(
        "person@example.test", "654321", "reset_password"
    ) is True
    assert ("starttls",) not in smtp.calls
    assert not any(call[0] == "login" for call in smtp.calls)
    assert "Recupera tu contraseña" in smtp.message["Subject"]


def test_smtp_adapter_fails_closed_when_not_configured(monkeypatch):
    monkeypatch.setattr(notifications.settings, "smtp_host", None)
    monkeypatch.setattr(notifications.settings, "smtp_from_email", None)

    def unexpected_smtp(*args, **kwargs):
        raise AssertionError("SMTP must not be opened when configuration is absent")

    monkeypatch.setattr(notifications.smtplib, "SMTP", unexpected_smtp)
    assert notifications.send_auth_code_email(
        "person@example.test", "123456", "verify_email"
    ) is False


def test_smtp_adapter_returns_false_when_provider_raises(monkeypatch):
    _configure_smtp(monkeypatch)

    class BrokenSMTP(FakeSMTP):
        def send_message(self, message):
            raise OSError("provider unavailable")

    monkeypatch.setattr(
        notifications.smtplib, "SMTP",
        lambda *args, **kwargs: BrokenSMTP(*args, **kwargs),
    )
    assert notifications.send_auth_code_email(
        "person@example.test", "123456", "verify_email"
    ) is False


def test_fcm_adapter_skips_provider_when_no_tokens(monkeypatch):
    def unexpected_firebase():
        raise AssertionError("Firebase must not initialize for an empty token list")

    monkeypatch.setattr(notifications, "_firebase", unexpected_firebase)
    assert notifications.send_fcm([], "SOS", "Ayuda", {"type": "sos"}) == (0, [])


def test_fcm_adapter_batches_tokens_and_reports_unregistered_tokens(monkeypatch):
    monkeypatch.setattr(notifications, "_firebase", lambda: object())
    batches = []

    class FakeMulticastMessage:
        def __init__(self, **kwargs):
            self.kwargs = kwargs

    class FakeAndroidConfig:
        def __init__(self, **kwargs):
            self.kwargs = kwargs

    class FakeResponse:
        def __init__(self, batch):
            self.success_count = len(batch) - 1
            self.responses = [
                SimpleNamespace(
                    success=(index != len(batch) - 1),
                    exception=None if index != len(batch) - 1
                    else SimpleNamespace(code="UNREGISTERED"),
                )
                for index, _ in enumerate(batch)
            ]

    def send_each_for_multicast(message):
        batch = message.kwargs["tokens"]
        batches.append(message)
        return FakeResponse(batch)

    messaging = SimpleNamespace(
        MulticastMessage=FakeMulticastMessage,
        AndroidConfig=FakeAndroidConfig,
        send_each_for_multicast=send_each_for_multicast,
    )
    monkeypatch.setitem(
        __import__("sys").modules,
        "firebase_admin",
        SimpleNamespace(messaging=messaging),
    )

    tokens = [f"token-{index}" for index in range(501)]
    sent, invalid = notifications.send_fcm(
        tokens, "SOS", "Necesito ayuda", {"type": "sos", "event_id": "42"}
    )

    assert [len(batch.kwargs["tokens"]) for batch in batches] == [500, 1]
    assert sent == 499
    assert invalid == ["token-499", "token-500"]
    first_message = batches[0]
    assert first_message.kwargs["data"]["event_id"] == "42"
    assert first_message.kwargs["data"]["title"] == "SOS"
    assert first_message.kwargs["android"].kwargs == {
        "priority": "high",
        "ttl": notifications.timedelta(minutes=5),
    }


def test_fcm_adapter_returns_safe_failure_when_firebase_unavailable(monkeypatch):
    monkeypatch.setattr(notifications, "_firebase", lambda: None)
    assert notifications.send_fcm(
        ["token-1"], "SOS", "Ayuda", {"type": "sos"}
    ) == (0, [])
