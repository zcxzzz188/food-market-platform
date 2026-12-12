import asyncio
import io
import sys
from datetime import date
from types import SimpleNamespace
from unittest.mock import AsyncMock, MagicMock

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

import main


KINDS = ("BUSINESS_LICENSE", "FOOD_BUSINESS_LICENSE", "HEALTH_CERTIFICATE")
TODAY = date(2026, 11, 30)


def certificate_fields(kind="BUSINESS_LICENSE", **changes):
    values = dict(name="测试主体", document_number="TEST-001", holder="测试经营者",
                  address="测试地址", business_scope="食品销售；餐饮服务",
                  valid_from="2026-01-01", valid_until="2099-12-31", long_term=False,
                  issuing_authority="测试签发机构")
    if kind == "HEALTH_CERTIFICATE":
        values.update(holder=None, address=None, business_scope=None)
    values.update(changes)
    return main.CertificateFields(**values)


def request_body(kind="BUSINESS_LICENSE"):
    return dict(source="test.png", certificateType=kind, merchantRef="mer_" + "1" * 32,
                submissionRef="scert_" + "2" * 32)


TEST_INTERNAL_TOKEN = "unit-test-internal-service-token"
AUTH_HEADERS = {"X-Internal-Service-Token": TEST_INTERNAL_TOKEN}


@pytest.fixture
def configured(monkeypatch):
    monkeypatch.setenv("DEEPSEEK_API_KEY", "unit-test-placeholder")
    monkeypatch.setenv("DEEPSEEK_MODEL", "unit-test-model")
    monkeypatch.setenv("AI_MIN_CONFIDENCE", "0.8")
    monkeypatch.setenv("AI_INTERNAL_AUTH_TOKEN", TEST_INTERNAL_TOKEN)
    monkeypatch.setenv("AI_WARMUP_ON_STARTUP", "false")
    monkeypatch.setattr(main, "read_file", lambda source: b"mock-image")
    monkeypatch.setattr(main, "read_ocr", lambda content: ("仅供测试的 OCR", 0.99))


def mock_deepseek(monkeypatch, responses):
    client = MagicMock()
    client.__aenter__ = AsyncMock(return_value=client)
    client.__aexit__ = AsyncMock(return_value=False)
    client.models.list = AsyncMock(return_value=SimpleNamespace(
        data=[SimpleNamespace(id="unit-test-model")]))
    client.chat.completions.create = AsyncMock(side_effect=[
        SimpleNamespace(choices=[SimpleNamespace(message=SimpleNamespace(content=content))])
        for content in responses
    ])
    constructor = MagicMock(return_value=client)
    monkeypatch.setattr(main, "AsyncOpenAI", constructor)
    return client, constructor


@pytest.mark.parametrize("kind", KINDS)
def test_rules_pass_for_each_certificate(kind):
    assert all(rule.passed for rule in main.check_rules(kind, certificate_fields(kind), TODAY))


@pytest.mark.parametrize("kind", KINDS)
def test_expired_certificate(kind):
    rules = main.check_rules(kind, certificate_fields(kind, valid_until="2026-11-29"), TODAY)
    assert not rules[1].passed
    assert rules[1].reason == "证照已过期"


@pytest.mark.parametrize("kind", KINDS)
def test_missing_required_field(kind):
    rules = main.check_rules(kind, certificate_fields(kind, document_number=None), TODAY)
    assert not rules[0].passed
    assert "document_number" in rules[0].reason


@pytest.mark.parametrize("kind", KINDS[:2])
@pytest.mark.parametrize("scope", ["服装零售", "日用品销售；不含食品销售"])
def test_scope_without_food(kind, scope):
    assert not main.check_rules(kind, certificate_fields(kind, business_scope=scope), TODAY)[2].passed


def test_health_certificate_does_not_require_business_scope():
    rule = main.check_rules("HEALTH_CERTIFICATE", certificate_fields("HEALTH_CERTIFICATE"), TODAY)[2]
    assert rule.passed and "不适用" in rule.reason


def test_expiry_today_and_long_term_license():
    assert main.check_rules("BUSINESS_LICENSE", certificate_fields(valid_until=TODAY), TODAY)[1].passed
    assert main.check_rules("BUSINESS_LICENSE", certificate_fields(valid_until=None, long_term=True), TODAY)[1].passed
    assert not main.check_rules("HEALTH_CERTIFICATE", certificate_fields("HEALTH_CERTIFICATE", valid_until=None, long_term=True), TODAY)[0].passed


@pytest.mark.parametrize("changes", [dict(valid_until=None), dict(valid_from="2100-01-01"),
                                     dict(long_term=True), dict(valid_from="2099-12-31", valid_until="2026-01-01")])
def test_uncertain_or_not_effective_validity(changes):
    assert not main.check_rules("BUSINESS_LICENSE", certificate_fields(**changes), TODAY)[1].passed


def test_pydantic_rejects_missing_field_and_invalid_conclusion():
    fields = certificate_fields().model_dump()
    del fields["document_number"]
    with pytest.raises(ValidationError):
        main.CertificateFields(**fields)
    with pytest.raises(ValidationError):
        main.VerifyResponse(conclusion="自动认证", reasons=["测试"], fields=None, confidence=1, rules=[])
    with pytest.raises(ValidationError):
        main.VerifyResponse(conclusion="需人工", reasons=["测试"], confidence=0, rules=[])
    with pytest.raises(ValidationError):
        main.Extraction(fields=certificate_fields(), confidence=1.1)


@pytest.mark.parametrize("kind", KINDS)
def test_json_parse_failure_retries_once(configured, monkeypatch, kind):
    payload = main.Extraction(fields=certificate_fields(kind), confidence=0.95).model_dump_json()
    client, constructor = mock_deepseek(monkeypatch, ["not-json", payload])
    result = asyncio.run(main.extract_fields("测试 OCR", kind))
    assert result.fields.document_number == "TEST-001"
    assert client.chat.completions.create.await_count == 2
    assert client.models.list.await_count == 1
    assert constructor.call_args.kwargs["max_retries"] == 0
    assert constructor.call_args.kwargs["timeout"] == 30
    assert client.chat.completions.create.call_args.kwargs["response_format"] == {"type": "json_object"}


def test_schema_failure_also_retries(configured, monkeypatch):
    payload = main.Extraction(fields=certificate_fields(), confidence=0.95).model_dump_json()
    client, _ = mock_deepseek(monkeypatch, ["{}", payload])
    assert asyncio.run(main.extract_fields("测试 OCR", "BUSINESS_LICENSE")).confidence == 0.95
    assert client.chat.completions.create.await_count == 2


def test_two_invalid_json_responses_transfer_to_human(configured, monkeypatch):
    client, _ = mock_deepseek(monkeypatch, [" ", "{invalid}"])
    body = TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).json()
    assert main.VerifyResponse(**body).conclusion == "需人工"
    assert client.chat.completions.create.await_count == 2
    assert body["fields"] is None


def test_unavailable_model_does_not_call_completion(configured, monkeypatch):
    client, _ = mock_deepseek(monkeypatch, [])
    monkeypatch.setenv("DEEPSEEK_MODEL", "not-available")
    result = TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).json()
    assert result["conclusion"] == "需人工"
    client.chat.completions.create.assert_not_awaited()


@pytest.mark.parametrize("kind", KINDS)
def test_http_pipeline_for_each_certificate(configured, monkeypatch, kind):
    payload = main.Extraction(fields=certificate_fields(kind), confidence=0.95).model_dump_json()
    mock_deepseek(monkeypatch, [payload])
    response = TestClient(main.app).post("/api/v1/verify", json=request_body(kind), headers=AUTH_HEADERS)
    assert response.status_code == 200
    parsed = main.VerifyResponse.model_validate(response.json())
    assert parsed.conclusion == "通过" and len(parsed.rules) == 3
    assert parsed.confidence == 0.95


@pytest.mark.parametrize("changes,confidence,expected", [
    (dict(valid_from="2019-01-01", valid_until="2020-01-01"), 0.99, "不通过"),
    (dict(document_number=None), 0.99, "不通过"),
    (dict(business_scope="服装销售"), 0.99, "不通过"),
    (dict(valid_from="2019-01-01", valid_until="2020-01-01"), 0.3, "需人工"),
    (dict(long_term=True), 0.99, "需人工"),
])
def test_conclusion_is_python_rule_result(configured, monkeypatch, changes, confidence, expected):
    payload = main.Extraction(fields=certificate_fields(**changes), confidence=confidence).model_dump_json()
    mock_deepseek(monkeypatch, [payload])
    parsed = main.VerifyResponse(**TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).json())
    assert parsed.conclusion == expected
    assert parsed.fields is not None


@pytest.mark.parametrize("ocr", [("", 0.99), ("文本", 0.3)])
def test_empty_or_low_confidence_ocr_does_not_call_llm(configured, monkeypatch, ocr):
    monkeypatch.setattr(main, "read_ocr", lambda content: ocr)
    extract = AsyncMock()
    monkeypatch.setattr(main, "extract_fields", extract)
    result = TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).json()
    assert result["conclusion"] == "需人工"
    extract.assert_not_awaited()


@pytest.mark.parametrize("stage", ["read_file", "read_ocr", "extract_fields"])
def test_dependency_failure_is_sanitized(configured, monkeypatch, stage):
    failure = RuntimeError("sensitive-third-party-detail")
    if stage == "extract_fields":
        monkeypatch.setattr(main, stage, AsyncMock(side_effect=failure))
    else:
        monkeypatch.setattr(main, stage, MagicMock(side_effect=failure))
    result = TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS)
    assert result.json()["conclusion"] == "需人工"
    assert "sensitive-third-party-detail" not in result.text


def test_missing_key_does_not_run_ocr(configured, monkeypatch):
    monkeypatch.delenv("DEEPSEEK_API_KEY")
    ocr = MagicMock()
    monkeypatch.setattr(main, "read_ocr", ocr)
    result = TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).json()
    assert result["conclusion"] == "需人工" and "DEEPSEEK_API_KEY" in result["reasons"][0]
    ocr.assert_not_called()


def test_total_timeout_transfers_to_human(configured, monkeypatch):
    real_timeout = asyncio.timeout
    monkeypatch.setattr(main.asyncio, "timeout", lambda seconds: real_timeout(0.02 if seconds == 60 else seconds))

    async def slow_extract(text, kind):
        await asyncio.sleep(0.1)

    monkeypatch.setattr(main, "extract_fields", slow_extract)
    body = TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).json()
    assert body["conclusion"] == "需人工" and "超时" in body["reasons"][0]


def test_single_llm_call_timeout_does_not_retry(configured, monkeypatch):
    client, _ = mock_deepseek(monkeypatch, [])
    real_timeout = asyncio.timeout
    monkeypatch.setattr(main.asyncio, "timeout", lambda seconds: real_timeout(0.02 if seconds == 30 else seconds))

    async def slow_call(**kwargs):
        await asyncio.sleep(0.1)

    client.chat.completions.create.side_effect = slow_call
    body = TestClient(main.app).post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).json()
    assert body["conclusion"] == "需人工" and "超时" in body["reasons"][0]
    assert client.chat.completions.create.await_count == 1


def test_local_file_boundary_and_missing_file(monkeypatch):
    root = main.Path(__file__).parent.resolve()
    monkeypatch.setenv("AI_LOCAL_FILE_ROOT", str(root))
    monkeypatch.delenv("AI_ALLOW_LOCAL_FILES", raising=False)
    with pytest.raises(ValueError):
        main.read_file("test_verify.py")
    monkeypatch.setenv("AI_ALLOW_LOCAL_FILES", "true")
    assert main.read_file("test_verify.py").startswith(b"import asyncio")
    with pytest.raises(ValueError):
        main.read_file("../README.md")
    with pytest.raises(FileNotFoundError):
        main.read_file("absent-certificate.png")


@pytest.mark.parametrize("source", ["s3://food-market-platform-private/obj_" + "3" * 32,
                                    "http://127.0.0.1:19000/food-market-platform-private/obj_" + "3" * 32])
def test_s3_private_get_uses_java_configuration(monkeypatch, source):
    monkeypatch.setenv("APP_OBJECT_STORAGE_ENDPOINT", "http://127.0.0.1:19000")
    monkeypatch.setenv("APP_OBJECT_STORAGE_ACCESS_KEY", "unit-test-placeholder")
    monkeypatch.setenv("APP_OBJECT_STORAGE_SECRET_KEY", "unit-test-placeholder")
    monkeypatch.setenv("APP_OBJECT_STORAGE_BUCKET", "food-market-platform-private")
    client = MagicMock(spec=["get_object", "close"])
    client.get_object.return_value = {"Body": io.BytesIO(b"image-data")}
    constructor = MagicMock(return_value=client)
    monkeypatch.setattr(main.boto3, "client", constructor)
    assert main.read_file(source) == b"image-data"
    client.get_object.assert_called_once_with(Bucket="food-market-platform-private", Key="obj_" + "3" * 32)
    client.close.assert_called_once_with()
    assert constructor.call_args.kwargs["config"].signature_version == "s3v4"


def test_other_minio_host_is_rejected(monkeypatch):
    monkeypatch.setenv("APP_OBJECT_STORAGE_ENDPOINT", "http://127.0.0.1:19000")
    with pytest.raises(ValueError):
        main.read_file("http://untrusted.example/food-market-platform-private/obj_" + "3" * 32)


@pytest.mark.parametrize("image_format", ["PNG", "JPEG", "PDF"])
def test_ocr_adapter_decodes_java_file_formats_without_network(monkeypatch, image_format):
    image = main.Image.new("RGB", (20, 20), "white")
    content = io.BytesIO()
    image.save(content, format=image_format)
    engine = MagicMock()
    engine.predict.return_value = [{"rec_texts": ["测试证照", "", "食品销售"],
                                    "rec_scores": [0.98, 0.01, 0.91]}]
    constructor = MagicMock(return_value=engine)
    monkeypatch.setitem(sys.modules, "paddleocr", SimpleNamespace(PaddleOCR=constructor))
    monkeypatch.setattr(main, "OCR_ENGINE", None)
    text, confidence = main.read_ocr(content.getvalue())
    assert text == "测试证照\n食品销售" and confidence == 0.91
    assert constructor.call_args.kwargs["lang"] == "ch"
    assert engine.predict.call_args.args[0].shape[2] == 3


def test_health_request_validation_and_only_two_routes(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_AUTH_TOKEN", TEST_INTERNAL_TOKEN)
    client = TestClient(main.app)
    assert client.get("/health").json() == {"status": "ok"}
    assert {route.path for route in main.app.routes} == {"/health", "/api/v1/verify"}
    invalid = request_body()
    invalid["certificateType"] = "UNKNOWN"
    assert client.post("/api/v1/verify", json=invalid, headers=AUTH_HEADERS).status_code == 422


def test_internal_service_auth_rejects_anonymous_wrong_and_unconfigured_calls(configured, monkeypatch):
    client = TestClient(main.app)
    assert client.post("/api/v1/verify", json=request_body()).status_code == 401
    assert client.post("/api/v1/verify", json=request_body(), headers={"X-Internal-Service-Token": "wrong"}).status_code == 401
    monkeypatch.delenv("AI_INTERNAL_AUTH_TOKEN", raising=False)
    assert client.post("/api/v1/verify", json=request_body(), headers=AUTH_HEADERS).status_code == 401


def test_lifespan_startup_warms_ocr_and_reports_health_header(monkeypatch):
    engine = MagicMock()
    engine.predict.return_value = [{"rec_texts": ["预热"], "rec_scores": [0.99]}]
    constructor = MagicMock(return_value=engine)
    monkeypatch.setitem(sys.modules, "paddleocr", SimpleNamespace(PaddleOCR=constructor))
    monkeypatch.setattr(main, "OCR_ENGINE", None)
    monkeypatch.setattr(main, "OCR_WARMED_UP", False)
    monkeypatch.setenv("AI_WARMUP_ON_STARTUP", "true")
    with TestClient(main.app) as client:
        resp = client.get("/health")
        assert resp.status_code == 200
        assert resp.json() == {"status": "ok"}
        assert resp.headers.get("X-AI-Warmed-Up") == "true"
        assert main.OCR_WARMED_UP is True
        constructor.assert_called_once()
        engine.predict.assert_called_once()
