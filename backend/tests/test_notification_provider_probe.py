"""Fail-closed tests for the manual real-provider staging probe.

These tests must never contact SMTP or Firebase.
"""
import json
from types import SimpleNamespace

import pytest

from scripts import test_notification_providers as probe


def test_probe_blocks_non_staging_even_with_both_opt_ins(monkeypatch):
    monkeypatch.setattr(probe.settings, "environment", "development")
    monkeypatch.setattr(probe.settings, "lifetrack_allow_real_provider_tests", "yes")

    with pytest.raises(SystemExit, match="ENVIRONMENT must be exactly 'staging'"):
        probe._require_opt_in(SimpleNamespace(confirm_send=True))


@pytest.mark.parametrize(
    ("environment_opt_in", "cli_confirmation"),
    [("", True), ("yes", False)],
)
def test_probe_requires_both_independent_opt_ins(
    monkeypatch, environment_opt_in, cli_confirmation
):
    monkeypatch.setattr(probe.settings, "environment", "staging")
    monkeypatch.setattr(probe.settings, "lifetrack_allow_real_provider_tests", environment_opt_in)

    with pytest.raises(SystemExit):
        probe._require_opt_in(SimpleNamespace(confirm_send=cli_confirmation))


def test_smtp_probe_blocks_recipient_outside_explicit_allowlist(monkeypatch):
    monkeypatch.setattr(probe.settings, "lifetrack_test_email_to", "unexpected@example.test")
    monkeypatch.setattr(probe.settings, "lifetrack_test_email_allowlist", "approved@example.test")
    monkeypatch.setattr(probe.notifications, "email_configured", lambda: True)
    monkeypatch.setattr(probe.settings, "smtp_starttls", True)
    monkeypatch.setattr(probe.settings, "smtp_username", None)
    monkeypatch.setattr(probe.settings, "smtp_password", None)

    def unexpected_send(*args, **kwargs):
        raise AssertionError("SMTP must not be called for a recipient outside the allowlist")

    monkeypatch.setattr(probe.notifications, "send_auth_code_email", unexpected_send)
    with pytest.raises(SystemExit, match="explicitly included"):
        probe._run_smtp("test-id")


def test_fcm_probe_blocks_service_account_project_mismatch_before_send(
    monkeypatch, tmp_path
):
    credential = tmp_path / "firebase-staging.json"
    credential.write_text(json.dumps({"project_id": "production-project"}), encoding="utf-8")
    monkeypatch.setattr(probe.settings, "firebase_service_account_path", str(credential))
    monkeypatch.setattr(probe.settings, "lifetrack_test_fcm_token", "staging-token-placeholder")
    monkeypatch.setattr(probe.settings, "lifetrack_test_firebase_project_id", "staging-project")

    def unexpected_send(*args, **kwargs):
        raise AssertionError("FCM must not be called when project IDs do not match")

    monkeypatch.setattr(probe.notifications, "send_fcm", unexpected_send)
    with pytest.raises(SystemExit, match="does not match"):
        probe._run_fcm("test-id")
