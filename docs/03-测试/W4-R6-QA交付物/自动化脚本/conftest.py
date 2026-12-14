# -*- coding: utf-8 -*-
import os

import pytest

from api_client import ApiClient


def _require(name):
    value = os.getenv(name)
    if not value:
        pytest.skip("未配置 %s，跳过依赖种子数据的用例" % name)
    return value


def _creds(user_var, pass_var, fallback_user_var=None, fallback_pass_var=None):
    user = os.getenv(user_var) or (os.getenv(fallback_user_var) if fallback_user_var else None)
    pwd = os.getenv(pass_var) or (os.getenv(fallback_pass_var) if fallback_pass_var else None)
    if not user or not pwd:
        pytest.skip("未配置 %s / %s，跳过需要登录的用例" % (user_var, pass_var))
    return user, pwd


@pytest.fixture(scope="session")
def client():
    return ApiClient()


@pytest.fixture(scope="session")
def admin_token(client):
    user, pwd = _creds("ADSCALE_ADMIN_USER", "ADSCALE_ADMIN_PASS")
    return client.login(user, pwd)[0]


@pytest.fixture(scope="session")
def assessor_token(client):
    user, pwd = _creds(
        "ADSCALE_ASSESSOR_USER", "ADSCALE_ASSESSOR_PASS",
        "ADSCALE_ADMIN_USER", "ADSCALE_ADMIN_PASS",
    )
    return client.login(user, pwd)[0]


@pytest.fixture(scope="session")
def seed():
    return {
        "subject_id": _require("ADSCALE_SUBJECT_ID"),
        "visit_id": _require("ADSCALE_VISIT_ID"),
        "scale_code": os.getenv("ADSCALE_SCALE_CODE", "H2-MMSE"),
        "other_scale_code": os.getenv("ADSCALE_OTHER_SCALE_CODE", "H7-GDS"),
    }


@pytest.fixture(scope="session")
def assessment_id():
    return _require("ADSCALE_ASSESSMENT_ID")


@pytest.fixture()
def invite(client, assessor_token, seed):
    # allowedSections 一期按整张量表编码存储（数据字典 v1.5）；fillerType：1 受试者 2 知情者
    sections = [seed["scale_code"]]
    data = client.create_invite(
        assessor_token, seed["subject_id"], seed["visit_id"], sections, filler_type=1
    )
    code = data.get("code") or data.get("inviteCode")
    invite_id = data.get("id") or data.get("inviteCodeId")
    if not code or not invite_id:
        pytest.fail("生成邀请码响应缺少 id/code：%r" % data)
    return {
        "id": invite_id,
        "code": code,
        "scale_code": seed["scale_code"],
        "sections": sections,
    }
