# -*- coding: utf-8 -*-
"""作答保存幂等与版本冲突自动化。

幂等口径（接口清单 v0.6 §7、数据字典 v1.5）：
  - 作答按 uk_item_response_assessment_item(assessment_id, item_code) 覆盖式 upsert，
    同一条目重复保存不产生重复行；
  - assessmentVersion 乐观锁：旧版本保存/重放返回 409 ASSESSMENT_VERSION_CONFLICT，
    data 含 currentVersion，且不改动服务端作答；
  - X-Request-Id 只用于链路追踪，不作为幂等键。
"""
import concurrent.futures
import uuid


def _responses(value="1"):
    return [
        {"itemCode": "MMSE-01", "value": value},
        {"itemCode": "MMSE-02", "value": value},
    ]


def _codes(responses):
    return [x["itemCode"] for x in responses]


def test_repeated_items_upsert_without_duplicates(client, assessor_token, assessment_id):
    version = client.get_assessment(assessor_token, assessment_id)["assessmentVersion"]
    first = client.save_responses(assessor_token, assessment_id, version, _responses("1"))
    assert first.status_code == 200
    version = first.json()["data"]["assessmentVersion"]

    second = client.save_responses(assessor_token, assessment_id, version, _responses("0"))
    assert second.status_code == 200
    assert second.json()["data"]["assessmentVersion"] > version

    responses = client.get_responses(assessor_token, assessment_id)
    codes = _codes(responses)
    assert codes.count("MMSE-01") == 1, "重复保存产生了重复作答：%r" % codes
    assert codes.count("MMSE-02") == 1, "重复保存产生了重复作答：%r" % codes


def test_replay_stale_version_conflicts_without_duplicates(client, assessor_token, assessment_id):
    version = client.get_assessment(assessor_token, assessment_id)["assessmentVersion"]
    request_id = uuid.uuid4().hex

    first = client.save_responses(assessor_token, assessment_id, version, _responses(), request_id)
    assert first.status_code == 200
    newer = first.json()["data"]["assessmentVersion"]

    # 相同请求（同一旧版本 + 同一 X-Request-Id）重放：409，不重复写入
    replay = client.save_responses(assessor_token, assessment_id, version, _responses(), request_id)
    assert replay.status_code == 409, "旧版本重放未返回 409：%s" % replay.status_code
    body = replay.json()
    assert body.get("code") == "ASSESSMENT_VERSION_CONFLICT", "错误码不符：%r" % body.get("code")
    assert (body.get("data") or {}).get("currentVersion") == newer

    responses = client.get_responses(assessor_token, assessment_id)
    codes = _codes(responses)
    assert codes.count("MMSE-01") == 1, "重放产生了重复作答：%r" % codes


def test_stale_version_returns_409(client, assessor_token, assessment_id):
    assessment = client.get_assessment(assessor_token, assessment_id)
    version = assessment["assessmentVersion"]
    stale = version - 1

    resp = client.save_responses(assessor_token, assessment_id, stale, _responses())
    assert resp.status_code == 409, "旧版本保存未返回 409：%s" % resp.status_code
    body = resp.json()
    assert body.get("code") == "ASSESSMENT_VERSION_CONFLICT"
    assert (body.get("data") or {}).get("currentVersion") == version

    still = client.get_assessment(assessor_token, assessment_id)["assessmentVersion"]
    assert still == version, "409 后服务端版本被改动：%s -> %s" % (version, still)


def test_concurrent_save_only_one_wins(client, assessor_token, assessment_id):
    version = client.get_assessment(assessor_token, assessment_id)["assessmentVersion"]

    def save(tag):
        return client.save_responses(
            assessor_token, assessment_id, version,
            [{"itemCode": "MMSE-03", "value": tag}],
            uuid.uuid4().hex,
        )

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        results = [f.result() for f in [pool.submit(save, "1"), pool.submit(save, "2")]]

    codes = sorted(r.status_code for r in results)
    assert codes == [200, 409], "并发保存应为一个 200、一个 409，实际：%r" % codes


def test_save_after_conflict_refresh_succeeds(client, assessor_token, assessment_id):
    version = client.get_assessment(assessor_token, assessment_id)["assessmentVersion"]
    request_id = uuid.uuid4().hex

    ok = client.save_responses(assessor_token, assessment_id, version, _responses(), request_id)
    assert ok.status_code == 200

    newer = ok.json()["data"]["assessmentVersion"]
    retry = client.save_responses(assessor_token, assessment_id, newer, _responses(), uuid.uuid4().hex)
    assert retry.status_code == 200
    assert retry.json()["data"]["assessmentVersion"] > newer
