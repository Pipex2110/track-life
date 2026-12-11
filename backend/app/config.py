import ipaddress

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

DEFAULT_JWT_SECRET = "CHANGE_THIS_TO_A_LONG_RANDOM_SECRET_BEFORE_DEPLOYMENT"


class Settings(BaseSettings):
    # "production" activa validaciones estrictas (secreto JWT real y largo).
    environment: str = "development"
    database_url: str = "postgresql+psycopg://lifetrack:change-me@db:5432/lifetrack"
    jwt_secret: str = DEFAULT_JWT_SECRET
    access_token_minutes: int = 30
    refresh_token_days: int = 30

    # Política aprobada H-05: retención GPS fija de 90 días, alineada con Android.
    # No se permite 0 (retención indefinida) ni otros plazos que creen divergencia.
    location_retention_days: int = Field(default=90, ge=90, le=90)
    sync_operation_retention_days: int = 90
    # Cada cuántos minutos corre la limpieza automática (0 = desactivada en desarrollo/test).
    maintenance_interval_minutes: int = 60

    # IPs/CIDR separados por coma autorizados para aportar X-Forwarded-For.
    # Por defecto solo loopback; ajustar a la IP real del proxy inverso.
    trusted_proxy_ips: str = "127.0.0.1"

    # Límite de intentos por IP en /auth/register, /auth/login y /auth/refresh.
    rate_limit_enabled: bool = True
    auth_rate_limit_per_minute: int = 10
    # SOS is limited per account across direct and offline-sync APIs.
    sos_rate_limit_per_minute: int = Field(default=5, ge=1, le=30)

    # Correo transaccional (SMTP). Si no se configura, los flujos quedan deshabilitados
    # de forma segura y los endpoints responden sin filtrar códigos.
    smtp_host: str | None = None
    smtp_port: int = 587
    smtp_username: str | None = None
    smtp_password: str | None = None
    smtp_from_email: str | None = None
    smtp_from_name: str = "Life Track"
    smtp_starttls: bool = True
    auth_code_minutes: int = 15

    # FCM: ruta a service-account JSON montado como secreto en el servidor.
    firebase_service_account_path: str | None = None

    # Google Sign-In: OAuth Web client ID used as the ID-token audience.
    google_web_client_id: str | None = None

    # Local-only controls consumed by the explicit staging provider probe.
    # They are inert in the API and default to a disabled state.
    lifetrack_allow_real_provider_tests: str = "no"
    lifetrack_test_email_to: str | None = None
    lifetrack_test_email_allowlist: str = ""
    lifetrack_test_fcm_token: str | None = None
    lifetrack_test_firebase_project_id: str | None = None

    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    @model_validator(mode="after")
    def validate_production_configuration(self):
        proxy_parts = self.trusted_proxy_ips.split(",")
        if not proxy_parts or any(not part.strip() for part in proxy_parts):
            raise ValueError("TRUSTED_PROXY_IPS no puede estar vacío ni contener elementos vacíos")
        if any(part.strip() == "*" for part in proxy_parts):
            raise ValueError("TRUSTED_PROXY_IPS debe declarar IPs/CIDR explícitas; no se permite *")
        try:
            proxy_networks = [
                ipaddress.ip_network(part.strip(), strict=False)
                for part in proxy_parts
            ]
        except ValueError as exc:
            raise ValueError("TRUSTED_PROXY_IPS contiene una IP/CIDR no válida") from exc

        if self.environment.lower() == "production":
            # This deployment has one fixed-address Caddy edge. Trust exact
            # proxy hosts only; trusting a whole Docker subnet lets any peer
            # on that subnet forge X-Forwarded-For.
            if any(network.prefixlen != network.max_prefixlen for network in proxy_networks):
                raise ValueError(
                    "En producción TRUSTED_PROXY_IPS debe contener IPs exactas (/32 o /128), no subredes"
                )
            if not self.rate_limit_enabled:
                raise ValueError("En producción RATE_LIMIT_ENABLED debe permanecer habilitado")
            if self.jwt_secret == DEFAULT_JWT_SECRET or len(self.jwt_secret) < 32:
                raise ValueError(
                    "En producción JWT_SECRET debe ser propio y tener al menos 32 caracteres"
                )
            if self.maintenance_interval_minutes <= 0:
                raise ValueError(
                    "En producción el mantenimiento periódico debe estar habilitado "
                    "para aplicar la retención GPS de 90 días"
                )
        return self


settings = Settings()
