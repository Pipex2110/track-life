#!/usr/bin/env python3
"""Run one explicitly authorized SMTP or FCM staging connectivity test.

This script never runs as part of CI and refuses to send unless both the
staging environment and two independent opt-in controls are present.
Run it from the backend directory so Pydantic loads backend/.env.
"""
from __future__ import annotations

import argparse
import json
import os
import secrets
import sys
import uuid
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(BACKEND_DIR))

from app import notifications  # noqa: E402
from app.config import settings  # noqa: E402


def _require_opt_in(args: argparse.Namespace) -> str:
    if settings.environment.strip().lower() != "staging":
        raise SystemExit("BLOCKED: ENVIRONMENT must be exactly 'staging'.")
    if os.getenv("LIFETRACK_ALLOW_REAL_PROVIDER_TESTS", "").strip().lower() != "yes":
        raise SystemExit("BLOCKED: set LIFETRACK_ALLOW_REAL_PROVIDER_TESTS=yes in the local staging environment.")
    if not args.confirm_send:
        raise SystemExit("BLOCKED: pass --confirm-send to authorize this one provider test.")
    return str(uuid.uuid4())


def _run_smtp(test_id: str) -> None:
    recipient = os.getenv("LIFETRACK_TEST_EMAIL_TO", "").strip()
    allowlist = {
        item.strip().lower()
        for item in os.getenv("LIFETRACK_TEST_EMAIL_ALLOWLIST", "").split(",")
        if item.strip()
    }
    if not recipient or recipient.lower() not in allowlist:
        raise SystemExit(
            "BLOCKED: LIFETRACK_TEST_EMAIL_TO must be explicitly included in "
            "LIFETRACK_TEST_EMAIL_ALLOWLIST."
        )
    if not notifications.email_configured():
        raise SystemExit("BLOCKED: SMTP_HOST and SMTP_FROM_EMAIL are required.")
    if not settings.smtp_starttls:
        raise SystemExit("BLOCKED: staging SMTP tests require STARTTLS.")
    if bool(settings.smtp_username) != bool(settings.smtp_password):
        raise SystemExit("BLOCKED: configure both SMTP_USERNAME and SMTP_PASSWORD, or neither.")

    code = f"{secrets.randbelow(1_000_000):06d}"
    if not notifications.send_auth_code_email(recipient, code, "verify_email"):
        raise SystemExit("FAIL: SMTP adapter did not confirm message submission; inspect staging server logs.")
    print(f"PASS: SMTP adapter accepted the staging test message (test_id={test_id}).")
    print("Verify receipt in the allowlisted test inbox; submission alone is not proof of inbox delivery.")


def _run_fcm(test_id: str) -> None:
    token = os.getenv("LIFETRACK_TEST_FCM_TOKEN", "").strip()
    expected_project = os.getenv("LIFETRACK_TEST_FIREBASE_PROJECT_ID", "").strip()
    credential_path = settings.firebase_service_account_path
    if not token:
        raise SystemExit("BLOCKED: LIFETRACK_TEST_FCM_TOKEN is required.")
    if not expected_project:
        raise SystemExit("BLOCKED: LIFETRACK_TEST_FIREBASE_PROJECT_ID is required.")
    if not credential_path:
        raise SystemExit("BLOCKED: FIREBASE_SERVICE_ACCOUNT_PATH is required.")
    path = Path(credential_path).expanduser()
    if not path.is_file():
        raise SystemExit("BLOCKED: Firebase service-account file does not exist.")
    try:
        credential_project = json.loads(path.read_text(encoding="utf-8")).get("project_id")
    except (OSError, json.JSONDecodeError) as exc:
        raise SystemExit(f"BLOCKED: cannot read Firebase service-account metadata ({type(exc).__name__}).")
    if credential_project != expected_project:
        raise SystemExit("BLOCKED: service-account project_id does not match LIFETRACK_TEST_FIREBASE_PROJECT_ID.")

    # Deliberately omit event_id and SOS fields: the Android service may display
    # this generic test notification, but it cannot enqueue an SOS acknowledgement.
    sent, invalid = notifications.send_fcm(
        [token],
        "Life Track · prueba de staging",
        f"Prueba controlada de conectividad FCM ({test_id}).",
        {"type": "provider_connectivity_test", "test_id": test_id},
    )
    if sent != 1 or invalid:
        raise SystemExit(
            f"FAIL: FCM did not accept exactly one test message (accepted={sent}, invalid_tokens={len(invalid)})."
        )
    print(f"PASS: FCM accepted one staging test message (test_id={test_id}).")
    print("Confirm that it appears on the designated staging device; FCM acceptance is not device-delivery proof.")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    choice = parser.add_mutually_exclusive_group(required=True)
    choice.add_argument("--smtp", action="store_true", help="send one message to the allowlisted test inbox")
    choice.add_argument("--fcm", action="store_true", help="send one data-only test notification to the staging device")
    parser.add_argument(
        "--confirm-send",
        action="store_true",
        help="explicitly authorize the selected external provider send",
    )
    args = parser.parse_args()
    test_id = _require_opt_in(args)
    if args.smtp:
        _run_smtp(test_id)
    else:
        _run_fcm(test_id)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
