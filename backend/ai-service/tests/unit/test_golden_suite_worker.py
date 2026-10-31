from app.workers.golden_suite_worker import GoldenSuiteRunEvent, _parse


def test_golden_suite_event_parser_accepts_durable_job_identity():
    event = _parse(
        b'{"runId":"run-1","tenantId":"tenant-1","botVersionId":"bot-1"}'
    )

    assert event == GoldenSuiteRunEvent(
        run_id="run-1", tenant_id="tenant-1", bot_version_id="bot-1"
    )


def test_golden_suite_event_parser_rejects_incomplete_messages():
    assert _parse(b'{"runId":"run-1"}') is None
    assert _parse(b'not-json') is None
