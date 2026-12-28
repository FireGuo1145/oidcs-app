package cn.flweb.oidcs.broker

/**
 * 第三方 Android 应用调用 OIDCS Broker 进行代理登录（等价 QQ 登录）的公开协议常量。
 */
object BrokerContract {
    /** 通过 startActivityForResult 拉起代理授权的 Intent Action */
    const val ACTION_AUTHORIZE = "cn.flweb.oidcs.broker.ACTION_AUTHORIZE"

    /** 请求参数 Extras / Deep Link Query 参数名 */
    const val EXTRA_CLIENT_ID = "client_id"
    const val EXTRA_REDIRECT_URI = "redirect_uri"
    const val EXTRA_SCOPE = "scope"
    const val EXTRA_STATE = "state"
    const val EXTRA_NONCE = "nonce"
    const val EXTRA_CODE_CHALLENGE = "code_challenge"
    const val EXTRA_CODE_CHALLENGE_METHOD = "code_challenge_method"
    const val EXTRA_SERVER_URL = "server_url"

    /** 返回结果 Extras */
    const val RESULT_CODE = "code"
    const val RESULT_STATE = "state"
    const val RESULT_SCOPE = "scope"
    const val RESULT_REDIRECT_URI = "redirect_uri"
    const val RESULT_CALLBACK_URL = "callback_url"
    const val RESULT_AUTH_TIME = "auth_time"
    const val RESULT_UID = "uid"
    const val RESULT_USERNAME = "username"
    const val RESULT_ERROR = "error"
    const val RESULT_ERROR_DESCRIPTION = "error_description"

    /** 默认内置 Broker 客户端配置 */
    const val DEFAULT_SERVER_URL = "https://account.flweb.cn"
    const val DEFAULT_BROKER_CLIENT_ID = "windypear-broker"
    const val DEFAULT_BROKER_REDIRECT_URI = "oidcs-broker://oauth/callback"
    const val DEFAULT_BROKER_SCOPE = "openid profile email phone"
}
