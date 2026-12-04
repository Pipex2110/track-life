from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

DEFAULT_JWT_SECRET = "CHANGE_THIS_TO_A_LONG_RANDOM_SECRET_BEFORE_DEPLOYMENT"


class Settings(BaseSettings):
    # "production" activa validaciones estrictas (secreto JWT real y largo).
    environment: str = "development"
    database_url: str = "postgresql+psycopg://lifetrack:change-me@db:5432/lifetrack"
    jwt_secret: str = DEFAULT_JWT_SECRET
    access_token_minutes: int = 30
    refresh_token_days: int = 30

    # Retención de datos (0 = conservar indefinidamente).
    location_retention_days: int = 90
    sync_operation_retention_days: int = 90
    # Cada cuántos minutos corre la limpieza automática (0 = desactivada).
    maintenance_interval_minutes: int = 60

    # Límite de intentos por IP en /auth/register, /auth/login y /auth/refresh.
    rate_limit_enabled: bool = True
    auth_rate_limit_per_minute: int = 10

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

    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    @model_validator(mode="after")
    def validate_production_secret(self):
        if self.environment.lower() == "production":
            if self.jwt_secret == DEFAULT_JWT_SECRET or len(self.jwt_secret) < 32:
                raise ValueError(
                    "En producción JWT_SECRET debe ser propio y tener al menos 32 caracteres"
                )
        return self


settings = Settings()
