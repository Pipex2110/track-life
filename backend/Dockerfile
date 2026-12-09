FROM python:3.12-slim
WORKDIR /app
RUN useradd --system --no-create-home --uid 10001 lifetrack
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app ./app
COPY alembic.ini ./alembic.ini
COPY alembic ./alembic
USER lifetrack
EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
  CMD python -c "import urllib.request,sys; sys.exit(0 if urllib.request.urlopen('http://127.0.0.1:8000/health/ready', timeout=4).status==200 else 1)"
# --proxy-headers: usa la IP real del cliente detrás de un proxy inverso (necesario para el límite de intentos).
# Single-worker only: rate limiting and WebSocket connections are process-local.
# Do not increase workers until shared rate limiting and a shared event broker exist.
CMD ["sh", "-c", "alembic upgrade head && exec uvicorn app.main:app --host 0.0.0.0 --port 8000 --proxy-headers --forwarded-allow-ips \"${TRUSTED_PROXY_IPS:-127.0.0.1}\" --workers 1"]