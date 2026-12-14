# -*- coding: utf-8 -*-
"""邀请码流程自动化：生成、校验、脱敏、一次性、过期、作废、授权范围、缺少邀请码头。

判定依据：接口清单 v0.6 §0.1（错误码与 HTTP 状态）、数据字典 v1.5
（allowed_sections 一期按整张量表编码存储；filler_type 1 受试者 / 2 知情者）。
"""
import datetime


def test_create_and_validate(client, invite):
    data = client.validate_invite(invite["code"])

    assert data.get("valid") is True, "校验响应 valid 应为 true：%r" % data
    assert data.get("allowedSections") == invite["sections"], "授权范围与生成时不一致"
    assert data.get("fillerType") == 1, "填表人身份应为 1（受试者）：%r" % data.get("fillerType")
    assert data.get("expiresAt"), "校验响应缺少有效期"

    assert data.get("subjectName"), "校验响应缺少受试者姓名"
    masked_no = str(data.get("subjectNoMasked") or "")
    assert "*" in masked_no, "受试者编号未脱敏：%r" % masked_no

    # 接口清单 v0.6：校验响应不含身份证全号
    for key in ("idCardNo", "idCard"):
        raw = str(data.get(key) or "")
        assert raw == "" or "*" in raw, "证件号未脱敏：%r" % raw


def test_single_use_after_submit(client, seed, assessment_id, invite):
    entered = client.enter_fill(invite["code"], seed["scale_code"])
    current_id = entered.get("assessmentId") or assessment_id
    version = entered.get("assessmentVersion") or 1

    item_code, value = client.first_item(entered.get("scaleDefinition"))
    saved = client.fill_save(
        invite["code"], current_id, version,
        [{"itemCode": item_code, "value": value}],
    )
    version = saved.get("assessmentVersion", version + 1)

    client.fill_submit(invite["code"], current_id, version)

    resp = client.request(
        "POST", "/api/v1/invite-codes/validate",
        json={"code": invite["code"]}, expected=None,
    )
    assert resp.status_code == 400, "已提交邀请码未按契约返回 400：%s" % resp.status_code
    assert "INVITE_CODE_INVALID" in resp.text, "已提交邀请码缺少错误码 INVITE_CODE_INVALID"


def test_expired_code_rejected(client, assessor_token, seed):
    past = (datetime.datetime.now() - datetime.timedelta(hours=1)).strftime("%Y-%m-%dT%H:%M:%S")
    data = client.create_invite(
        assessor_token, seed["subject_id"], seed["visit_id"],
        [seed["scale_code"]], filler_type=1, expires_at=past
    )
    code = data.get("code") or data.get("inviteCode")
    assert code, "过期码种子创建失败：%r" % data

    resp = client.request("POST", "/api/v1/invite-codes/validate", json={"code": code}, expected=None)
    assert resp.status_code == 400, "过期码校验未返回 400：%s" % resp.status_code
    assert "INVITE_CODE_INVALID" in resp.text, "过期码校验缺少错误码 INVITE_CODE_INVALID"

    resp = client.request(
        "POST", "/api/v1/fill/enter",
        headers={"X-Invite-Code": code},
        json={"scaleCode": seed["scale_code"]}, expected=None,
    )
    assert resp.status_code == 400, "过期码进入填写未返回 400：%s" % resp.status_code
    assert "INVITE_CODE_INVALID" in resp.text, "过期码进入填写缺少错误码 INVITE_CODE_INVALID"


def test_revoked_code_rejected(client, assessor_token, invite):
    client.revoke_invite(assessor_token, invite["id"])

    resp = client.request(
        "POST", "/api/v1/invite-codes/validate",
        json={"code": invite["code"]}, expected=None,
    )
    assert resp.status_code == 400, "作废码未返回 400：%s" % resp.status_code
    assert "INVITE_CODE_INVALID" in resp.text, "作废码缺少错误码 INVITE_CODE_INVALID"


def test_only_authorized_scale_can_enter(client, seed, invite):
    entered = client.enter_fill(invite["code"], seed["scale_code"])
    assert entered.get("assessmentId"), "填写模式未返回 assessmentId"
    assert entered.get("scaleDefinition"), "填写模式缺少量表定义"

    resp = client.request(
        "POST", "/api/v1/fill/enter",
        headers={"X-Invite-Code": invite["code"]},
        json={"scaleCode": seed["other_scale_code"]}, expected=None,
    )
    assert resp.status_code == 400, "未授权量表进入未返回 400：%s" % resp.status_code
    assert "INVITE_CODE_INVALID" in resp.text, "未授权量表缺少错误码 INVITE_CODE_INVALID"


def test_fill_rejects_missing_invite_header(client, seed):
    resp = client.request(
        "POST", "/api/v1/fill/enter",
        json={"scaleCode": seed["scale_code"]}, expected=None,
    )
    assert resp.status_code == 400, "缺少邀请码头未按契约返回 400：%s" % resp.status_code
    assert "VALIDATION_FAILED" in resp.text or "INVITE_CODE_INVALID" in resp.text
