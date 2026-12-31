package io.legado.app.help.config

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.legado.app.utils.getBoolean
import io.legado.app.utils.putBoolean
import io.legado.app.utils.putLong
import io.legado.app.utils.putString
import io.legado.app.utils.remove
import splitties.init.appCtx

@Suppress("ConstPropertyName")
object LocalConfig : SharedPreferences
by appCtx.getSharedPreferences("local", Context.MODE_PRIVATE) {

    private const val versionCodeKey = "appVersionCode"
    private const val rssSourceVersionKey = "rssSourceVersion"
    private const val rssSourceVersion = 8
    private const val txtTocRuleVersionKey = "txtTocRuleVersion"
    private const val txtTocRuleVersion = 3
    private const val dictRuleVersionKey = "needUpDictRule"
    private const val dictRuleVersion = 2

    /**
     * 本地密码,用来对需要备份的敏感信息加密,如 webdav 配置等
     */
    var password: String?
        get() = getString("password", null)
        set(value) {
            if (value != null) {
                putString("password", value)
            } else {
                remove("password")
            }
        }

    var lastBackup: Long
        get() = getLong("lastBackup", 0)
        set(value) {
            putLong("lastBackup", value)
        }

    var privacyPolicyOk: Boolean
        get() = getBoolean("privacyPolicyOk")
        set(value) {
            putBoolean("privacyPolicyOk", value)
        }

    val readHelpVersionIsLast: Boolean
        get() = isLastVersion(1, "readHelpVersion", "firstRead")

    val backupHelpVersionIsLast: Boolean
        get() = isLastVersion(1, "backupHelpVersion", "firstBackup")

    val webDavBookHelpVersionIsLast: Boolean
        get() = isLastVersion(1, "webDavBookHelpVersion", "firstOpenWebDavBook")

    val ruleHelpVersionIsLast: Boolean
        get() = isLastVersion(1, "ruleHelpVersion")

    // 只读判断，不能在 getter 里写版本号：必须等导入成功后再 mark*Updated，失败下次冷启动重试。
    val needUpTxtTocRule: Boolean
        get() = getInt(txtTocRuleVersionKey, 0) < txtTocRuleVersion

    val needUpRssSources: Boolean
        get() = getInt(rssSourceVersionKey, 0) < rssSourceVersion

    fun markRssSourcesUpdated() {
        edit { putInt(rssSourceVersionKey, rssSourceVersion) }
    }

    fun markTxtTocRulesUpdated() {
        edit { putInt(txtTocRuleVersionKey, txtTocRuleVersion) }
    }

    val needUpDictRule: Boolean
        get() = getInt(dictRuleVersionKey, 0) < dictRuleVersion

    fun markDictRulesUpdated() {
        edit { putInt(dictRuleVersionKey, dictRuleVersion) }
    }

    var versionCode
        get() = getLong(versionCodeKey, 0)
        set(value) {
            edit { putLong(versionCodeKey, value) }
        }

    @Suppress("SameParameterValue")
    private fun isLastVersion(
        lastVersion: Int,
        versionKey: String,
        firstOpenKey: String? = null
    ): Boolean {
        var version = getInt(versionKey, 0)
        if (version == 0 && firstOpenKey != null) {
            if (!getBoolean(firstOpenKey, true)) {
                version = 1
            }
        }
        if (version < lastVersion) {
            edit { putInt(versionKey, lastVersion) }
            return false
        }
        return true
    }

    var bookInfoDeleteAlert: Boolean
        get() = getBoolean("bookInfoDeleteAlert", true)
        set(value) {
            putBoolean("bookInfoDeleteAlert", value)
        }

    var aiProviderListShowDisabled: Boolean
        get() = getBoolean("aiProviderListShowDisabled")
        set(value) {
            putBoolean("aiProviderListShowDisabled", value)
        }

    var ttsEngineListShowDisabled: Boolean
        get() = getBoolean("ttsEngineListShowDisabled")
        set(value) {
            putBoolean("ttsEngineListShowDisabled", value)
        }

    var ttsVoiceDrawerGrouped: Boolean
        get() = getBoolean("ttsVoiceDrawerGrouped", true)
        set(value) {
            putBoolean("ttsVoiceDrawerGrouped", value)
        }

    var ttsVoiceManagerGrouped: Boolean
        get() = getBoolean("ttsVoiceManagerGrouped", true)
        set(value) {
            putBoolean("ttsVoiceManagerGrouped", value)
        }

    var deleteBookOriginal: Boolean
        get() = getBoolean("deleteBookOriginal")
        set(value) {
            putBoolean("deleteBookOriginal", value)
        }

    var appCrash: Boolean
        get() = getBoolean("appCrash")
        set(value) {
            putBoolean("appCrash", value)
        }

}
