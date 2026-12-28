# OIDCS Android Broker App (`mochi-compose`)

基于 [feice11/mochi-compose](https://github.com/feice11/mochi-compose) (`0.8.5`) 实现的 OIDCS 安卓代理登录客户端（Broker）及第三方调用示例应用。

## 模块结构

- `:broker-app` (`cn.flweb.oidcs.broker`)：OIDCS 代理授权主应用
  - `WebViewLoginActivity`：内嵌浏览器 OAuth2 + PKCE 登录，拦截 `oidcs-broker://oauth/callback` 并调用 `POST /api/broker/mobile/auth/exchange` 绑定本机可信设备与 Broker 会话
  - `BrokerAuthorizeActivity`：第三方应用代理授权确认页（支持多账号切换、权限范围展示、拒绝/授权、网页扫码登录确认 `oidcs-broker://login`）
  - `MainActivity`：账号管理、服务器配置、可信设备管理（查询/吊销）与最近授权记录
- `:demo-client` (`cn.flweb.oidcs.demo`)：第三方应用示例，演示通过 Intent 或 Deep Link 拉起 `:broker-app`，再用返回的 `code` 调标准 `/v1/login/oauth/token` 换取等价的 OIDC `access_token`、`id_token` 与 `/v1/login/oauth/userinfo`。

## 第三方应用接入方式（等价 QQ 登录）

### 方式一：Intent (`startActivityForResult`)

```kotlin
val intent = Intent("cn.flweb.oidcs.broker.ACTION_AUTHORIZE").apply {
    setPackage("cn.flweb.oidcs.broker")
    putExtra("client_id", "<已审核的应用 client_id>")
    putExtra("redirect_uri", "myapp://oauth/callback")
    putExtra("scope", "openid profile email")
    putExtra("state", state)
    putExtra("nonce", nonce)
    putExtra("code_challenge", codeChallenge)
    putExtra("code_challenge_method", "S256")
}
launcher.launch(intent)
```

成功返回 `Activity.RESULT_OK`，结果包含 `code`、`state`、`scope`、`redirect_uri`、`callback_url`、`auth_time`、`uid`、`username`。

### 方式二：Deep Link (`oidcs-broker://authorize`)

```text
oidcs-broker://authorize?client_id=...&redirect_uri=myapp://oauth/callback&scope=openid+profile+email&state=...&nonce=...&code_challenge=...&code_challenge_method=S256
```

用户确认授权后，Broker 会拉起 `redirect_uri?code=...&state=...` 回调原应用。

### 等价性

第三方应用拿到 `code` 后，直接调用标准 OIDC 令牌端点 `POST /v1/login/oauth/token`（`grant_type=authorization_code` + `code_verifier`），即可获得与浏览器 OAuth2 授权流程完全等价的 `access_token`、`refresh_token` 与 RS256 签名的 `id_token`。

## 构建命令

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ./gradlew :broker-app:assembleDebug :demo-client:assembleDebug
```
