# -*- coding: utf-8 -*-
"""ADScale 接口自动化公共客户端（对齐接口清单 v0.6 / 数据字典 v1.5）。

环境变量：
  ADSCALE_BASE_URL       服务端地址，默认 http://localhost:8080
  ADSCALE_ADMIN_USER     管理员账号
  ADSCALE_ADMIN_PASS     管理员密码
  ADSCALE_ASSESSOR_USER  评估者账号（可选，默认取管理员）
  ADSCALE_ASSESSOR_PASS  评估者密码（可选）
  ADSCALE_SUBJECT_ID     已存在的受试者 UUID
  ADSCALE_VISIT_ID       已存在的访视 UUID
  ADSCALE_ASSESSMENT_ID  已存在的量表实例 UUID
  ADSCALE_SCALE_CODE     量表编码，默认 H2-MMSE
  ADSCALE_OTHER_SCALE_CODE  未授权量表编码，默认 H7-GDS
"""
import json
import os
import uuid

import requests


class ApiError(AssertionError):
    pass


class ApiClient:
    def __init__(self, base_url=None):
        self.base_url = (base_url or os.getenv("ADSCALE_BASE_URL", "http://localhost:8080")).rstrip("/")
        self.session = requests.Session()
        self.session.headers.update({"Accept": "application/json"})

    # ---------- 基础 ----------
    def request(self, method, path, *, token=None, headers=None, expected=(200, 201), **kwargs):
        hdrs = dict(headers or {})
        if token:
            hdrs["Authorization"] = "Bearer " + token
        if "X-Request-Id" not in hdrs:
            # 接口清单 v0.6 §0.1：X-Request-Id 仅用于链路追踪，不作为幂等键
            hdrs["X-Request-Id"] = uuid.uuid4().hex
        url = self.base_url + path
        resp = self.session.request(method, url, headers=hdrs, timeout=15, **kwargs)
        if expected is not None and resp.status_code not in expected:
            raise ApiError(
                "%s %s 期望 %s，实际 %s：%s" % (method, path, expected, resp.status_code, resp.text[:500])
            )
        return resp

    def json(self, method, path, **kwargs):
        return self.request(method, path, **kwargs).json()

    # ---------- 认证 ----------
    def login(self, username, password):
        resp = self.request(
            "POST", "/api/v1/auth/login",
            json={"username": username, "password": password},
        )
        data = resp.json().get("data") or {}
        token = data.get("token")
        if not token:
            raise ApiError("登录响应缺少 token：%s" % resp.text[:300])
        return token, data

    # ---------- 邀请码 ----------
    def create_invite(self, token, subject_id, visit_id, sections, filler_type=1, expires_at=None):
        """生成邀请码。

        sections 按数据字典 v1.5「一期按整张量表编码存储」，传 ["H2-MMSE"]；
        filler_type 为 smallint：1 受试者本人，2 知情者/家属。
        """
        body = {
            "subjectId": subject_id,
            "visitId": visit_id,
            "allowedSections": sections,
            "fillerType": int(filler_type),
        }
        if expires_at:
            body["expiresAt"] = expires_at
        return self.request("POST", "/api/v1/invite-codes", token=token, json=body).json()["data"]

    def validate_invite(self, code):
        return self.request("POST", "/api/v1/invite-codes/validate", json={"code": code}).json()["data"]

    def revoke_invite(self, token, invite_id):
        return self.request("POST", "/api/v1/invite-codes/%s/revoke" % invite_id, token=token)

    # ---------- 填写模式（邀请码只走 X-Invite-Code 请求头，不入 URL） ----------
    def enter_fill(self, code, scale_code=None):
        scale_code = scale_code or os.getenv("ADSCALE_SCALE_CODE", "H2-MMSE")
        return self.request(
            "POST", "/api/v1/fill/enter",
            headers={"X-Invite-Code": code},
            json={"scaleCode": scale_code},
        ).json()["data"]

    def fill_save(self, code, assessment_id, version, responses):
        return self.request(
            "PUT", "/api/v1/fill/assessments/%s/responses" % assessment_id,
            headers={"X-Invite-Code": code},
            json={"assessmentVersion": version, "responses": responses},
        ).json()["data"]

    def fill_submit(self, code, assessment_id, version):
        return self.request(
            "POST", "/api/v1/fill/assessments/%s/submit" % assessment_id,
            headers={"X-Invite-Code": code},
            json={"assessmentVersion": version},
        ).json()["data"]

    # ---------- 评估者作答 ----------
    def get_assessment(self, token, assessment_id):
        return self.request("GET", "/api/v1/assessments/%s" % assessment_id, token=token).json()["data"]

    def get_responses(self, token, assessment_id):
        """返回作答列表（ApiResponse.data 为 List<ItemResponse>）。"""
        data = self.request("GET", "/api/v1/assessments/%s/responses" % assessment_id, token=token).json()["data"]
        if isinstance(data, dict):
            return data.get("items") or data.get("responses") or []
        return data or []

    def save_responses(self, token, assessment_id, version, responses, request_id=None):
        headers = {"X-Request-Id": request_id} if request_id else None
        return self.request(
            "PUT", "/api/v1/assessments/%s/responses" % assessment_id,
            token=token, headers=headers,
            json={"assessmentVersion": version, "responses": responses},
        )

    @staticmethod
    def first_item(scale_definition):
        """从量表定义中取第一个条目的编码与首个选项编码，避免脚本硬编码条目编号。"""
        definition = scale_definition
        if isinstance(definition, str):
            try:
                definition = json.loads(definition)
            except ValueError:
                definition = None
        items = (definition or {}).get("items") if isinstance(definition, dict) else None
        if not items:
            return "MMSE.2.1", "1"
        item = items[0]
        value = "1"
        options = item.get("options") or []
        if options and isinstance(options[0], dict) and options[0].get("code") is not None:
            value = str(options[0]["code"])
        return item.get("code") or item.get("itemCode") or "MMSE.2.1", value
