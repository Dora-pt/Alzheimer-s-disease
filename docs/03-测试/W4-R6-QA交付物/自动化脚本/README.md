# 邀请码与幂等接口自动化脚本

对应 W4 R6 任务“邀请码与幂等接口自动化脚本”。脚本为接口级自动化，C/S 与 B/S 两套口径共用，对齐接口清单 v0.6 与数据字典 v1.5。

## 目录

| 文件 | 说明 |
|---|---|
| `api_client.py` | 登录、邀请码、填写模式、作答保存与查询的请求封装 |
| `conftest.py` | 环境变量、令牌、种子数据与邀请码 fixture |
| `test_invite_code.py` | 生成、校验、脱敏、一次性、过期、作废、授权范围、缺少邀请码头 |
| `test_idempotency.py` | 同一条目唯一键 upsert、旧版本重放 409、并发保存、冲突后重试 |
| `pytest.ini` | 测试发现与告警配置 |
| `requirements.txt` | requests 与 pytest 依赖 |

## 环境

- Python 3.11 及以上
- 可访问的测试环境服务端
- 已存在的受试者、访视、量表实例（可由 UI 或 SQL 种子生成）

```bash
pip install -r requirements.txt
```

## 环境变量

| 变量 | 必填 | 说明 |
|---|---|---|
| `ADSCALE_BASE_URL` | 否 | 默认 `http://localhost:8080` |
| `ADSCALE_ADMIN_USER` | 是 | 管理员账号 |
| `ADSCALE_ADMIN_PASS` | 是 | 管理员密码 |
| `ADSCALE_ASSESSOR_USER` | 否 | 评估者账号，默认取管理员 |
| `ADSCALE_ASSESSOR_PASS` | 否 | 评估者密码，默认取管理员密码 |
| `ADSCALE_SUBJECT_ID` | 是 | 受试者 UUID |
| `ADSCALE_VISIT_ID` | 是 | 访视 UUID |
| `ADSCALE_ASSESSMENT_ID` | 是 | MMSE 量表实例 UUID |
| `ADSCALE_SCALE_CODE` | 否 | 默认 `H2-MMSE` |
| `ADSCALE_OTHER_SCALE_CODE` | 否 | 未授权量表编码，默认 `H7-GDS` |

## 运行

```bash
pytest -q
pytest test_invite_code.py -q
pytest test_idempotency.py -q --junitxml=report.xml
```

退出码 0 表示全部通过，1 表示存在失败，5 表示没有收集到用例。未配置种子数据时，依赖种子数据的用例会 skip，不记为失败。

## 判定口径

- 邀请码校验响应 `valid=true`，`allowedSections` 与生成时一致（一期按整张量表编码存储），`fillerType` 与生成时一致（1 受试者 / 2 知情者），且返回 `expiresAt` 与受试者姓名；`subjectNoMasked` 必须含 `*`，不得返回证件号全号。
- 已使用、已过期、已作废的邀请码在 validate 与 fill/enter 均返回 400，错误码为 `INVITE_CODE_INVALID`。
- 填写模式只允许进入授权范围内的量表，未授权量表返回 400 `INVITE_CODE_INVALID`；缺少 `X-Invite-Code` 请求头返回 400。
- 作答按 `uk_item_response_assessment_item(assessment_id, item_code)` 覆盖式 upsert：同一条目重复保存不产生重复行，版本号递增。
- 旧 `assessmentVersion` 保存或重放必须返回 409 `ASSESSMENT_VERSION_CONFLICT`，`data.currentVersion` 等于服务端最新版本，且不改动服务端作答。
- `X-Request-Id` 仅用于链路追踪，不作为幂等键；同一请求重放不再返回 200。
- 两个并发请求使用同一版本时，只允许一个 200，另一个 409。
- 冲突后按 `currentVersion` 重试成功，版本号继续递增。
- 邀请码只通过请求体或 `X-Invite-Code` 请求头传递，不进入 URL。

## 边界

- 脚本不启动浏览器，不覆盖页面渲染、拖拽、全屏与高 DPI。
- 脚本不直接查数据库，重复数据通过查询接口与响应字段判断。
- 过期邀请码用例通过创建过去时间的 `expiresAt` 构造；若测试环境拒绝创建过期码，需运维预置过期码数据。
- 创建邀请码使用评估者或管理员令牌；演示环境无用户管理接口，受试者与访视种子数据需提前准备。
