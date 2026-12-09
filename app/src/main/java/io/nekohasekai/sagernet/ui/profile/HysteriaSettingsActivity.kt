package io.nekohasekai.sagernet.ui.profile

import android.os.Bundle
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreference
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.EditTextPreferenceModifiers
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.ktx.applyDefaultValues
import moe.matsuri.nb4a.ui.SimpleMenuPreference

class HysteriaSettingsActivity : ProfileSettingsActivity<HysteriaBean>() {

    override fun createEntity() = HysteriaBean().applyDefaultValues()

    override fun HysteriaBean.init() {
        DataStore.profileName = name
        DataStore.protocolVersion = protocolVersion
        DataStore.serverAddress = serverAddress
        DataStore.serverPorts = serverPorts
        DataStore.serverObfs = obfuscation
        DataStore.serverAuthType = authPayloadType
        DataStore.serverProtocolInt = protocol
        DataStore.serverPassword = authPayload
        DataStore.serverSNI = sni
        DataStore.serverALPN = alpn
        DataStore.serverCertificates = caText
        DataStore.serverAllowInsecure = allowInsecure
        DataStore.serverUploadSpeed = uploadMbps
        DataStore.serverDownloadSpeed = downloadMbps
        DataStore.serverStreamReceiveWindow = streamReceiveWindow
        DataStore.serverConnectionReceiveWindow = connectionReceiveWindow
        DataStore.serverDisableMtuDiscovery = disableMtuDiscovery
        DataStore.serverHopInterval = hopInterval
        DataStore.serverHopIntervalMax = hopIntervalMax
        DataStore.serverObfsType = obfsType
        DataStore.serverObfsMinPacketSize = obfsMinPacketSize
        DataStore.serverObfsMaxPacketSize = obfsMaxPacketSize
        DataStore.serverBbrProfile = bbrProfile
        DataStore.serverDisableChromeParrot = disableChromeParrot
        DataStore.serverTlsFragment = tlsFragment
        DataStore.serverTlsRecordFragment = tlsRecordFragment
        DataStore.serverCertPublicKeySha256 = certPublicKeySha256
        DataStore.serverEnableECH = enableECH
        DataStore.serverECHConfig = echConfig
        DataStore.serverECHQueryServerName = echQueryServerName
        DataStore.serverRealmUrl = realmServerUrl
        DataStore.serverRealmToken = realmToken
        DataStore.serverRealmId = realmId
        DataStore.serverRealmStunServers = realmStunServers
        DataStore.serverRealmIpVersion = realmIpVersion
    }

    override fun HysteriaBean.serialize() {
        name = DataStore.profileName
        protocolVersion = DataStore.protocolVersion
        serverAddress = DataStore.serverAddress
        serverPorts = DataStore.serverPorts
        obfuscation = DataStore.serverObfs
        authPayloadType = DataStore.serverAuthType
        authPayload = DataStore.serverPassword
        protocol = DataStore.serverProtocolInt
        sni = DataStore.serverSNI
        alpn = DataStore.serverALPN
        caText = DataStore.serverCertificates
        allowInsecure = DataStore.serverAllowInsecure
        uploadMbps = DataStore.serverUploadSpeed
        downloadMbps = DataStore.serverDownloadSpeed
        streamReceiveWindow = DataStore.serverStreamReceiveWindow
        connectionReceiveWindow = DataStore.serverConnectionReceiveWindow
        disableMtuDiscovery = DataStore.serverDisableMtuDiscovery
        hopInterval = DataStore.serverHopInterval
        hopIntervalMax = DataStore.serverHopIntervalMax
        obfsType = DataStore.serverObfsType
        obfsMinPacketSize = DataStore.serverObfsMinPacketSize
        obfsMaxPacketSize = DataStore.serverObfsMaxPacketSize
        bbrProfile = DataStore.serverBbrProfile
        disableChromeParrot = DataStore.serverDisableChromeParrot
        tlsFragment = DataStore.serverTlsFragment
        tlsRecordFragment = DataStore.serverTlsRecordFragment
        certPublicKeySha256 = DataStore.serverCertPublicKeySha256
        enableECH = DataStore.serverEnableECH
        echConfig = DataStore.serverECHConfig
        echQueryServerName = DataStore.serverECHQueryServerName
        realmServerUrl = DataStore.serverRealmUrl
        realmToken = DataStore.serverRealmToken
        realmId = DataStore.serverRealmId
        realmStunServers = DataStore.serverRealmStunServers
        realmIpVersion = DataStore.serverRealmIpVersion
    }

    override fun PreferenceFragmentCompat.createPreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        addPreferencesFromResource(R.xml.hysteria_preferences)

        val authType = findPreference<SimpleMenuPreference>(Key.SERVER_AUTH_TYPE)!!
        val authPayload = findPreference<EditTextPreference>(Key.SERVER_PASSWORD)!!
        authPayload.isVisible = authType.value != "${HysteriaBean.TYPE_NONE}"
        authType.setOnPreferenceChangeListener { _, newValue ->
            authPayload.isVisible = newValue != "${HysteriaBean.TYPE_NONE}"
            true
        }

        val protocol = findPreference<SimpleMenuPreference>(Key.SERVER_PROTOCOL)!!
        val alpn = findPreference<EditTextPreference>(Key.SERVER_ALPN)!!

        // HY2-only preferences (obfs type/gecko sizes, hop max, BBR,
        // chrome parrot, realm); TLS extras below apply to both versions.
        val hy2OnlyKeys = listOf(
            Key.SERVER_OBFS_TYPE, Key.SERVER_OBFS_MIN_PACKET_SIZE,
            Key.SERVER_OBFS_MAX_PACKET_SIZE, Key.SERVER_HOP_INTERVAL_MAX,
            Key.SERVER_BBR_PROFILE, Key.SERVER_DISABLE_CHROME_PARROT,
        )

        fun updateVersion(v: Int) {
            val isV2 = v == 2
            hy2OnlyKeys.forEach { key ->
                findPreference<androidx.preference.Preference>(key)!!.isVisible = isV2
            }
            findPreference<androidx.preference.PreferenceCategory>("serverRealmCategory")!!.isVisible =
                isV2
            if (v == 2) {
                authPayload.isVisible = true
                //
                authType.isVisible = false
                protocol.isVisible = false
                alpn.isVisible = false
                //
                findPreference<EditTextPreference>(Key.SERVER_STREAM_RECEIVE_WINDOW)!!.isVisible =
                    false
                findPreference<EditTextPreference>(Key.SERVER_CONNECTION_RECEIVE_WINDOW)!!.isVisible =
                    false
                findPreference<SwitchPreference>(Key.SERVER_DISABLE_MTU_DISCOVERY)!!.isVisible =
                    false
                //
                authPayload.title = resources.getString(R.string.password)
            } else {
                authType.isVisible = true
                authPayload.isVisible = true
                protocol.isVisible = true
                alpn.isVisible = true
                //
                findPreference<EditTextPreference>(Key.SERVER_STREAM_RECEIVE_WINDOW)!!.isVisible =
                    true
                findPreference<EditTextPreference>(Key.SERVER_CONNECTION_RECEIVE_WINDOW)!!.isVisible =
                    true
                findPreference<SwitchPreference>(Key.SERVER_DISABLE_MTU_DISCOVERY)!!.isVisible =
                    true
                //
                authPayload.title = resources.getString(R.string.hysteria_auth_payload)
            }
        }
        findPreference<SimpleMenuPreference>(Key.PROTOCOL_VERSION)!!.setOnPreferenceChangeListener { _, newValue ->
            updateVersion(newValue.toString().toIntOrNull() ?: 1)
            true
        }
        updateVersion(DataStore.protocolVersion)

        findPreference<EditTextPreference>(Key.SERVER_UPLOAD_SPEED)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_DOWNLOAD_SPEED)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_STREAM_RECEIVE_WINDOW)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_CONNECTION_RECEIVE_WINDOW)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }

        findPreference<EditTextPreference>(Key.SERVER_PASSWORD)!!.apply {
            summaryProvider = PasswordSummaryProvider
        }
        findPreference<EditTextPreference>(Key.SERVER_OBFS)!!.apply {
            summaryProvider = PasswordSummaryProvider
        }

        findPreference<EditTextPreference>(Key.SERVER_HOP_INTERVAL)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_HOP_INTERVAL_MAX)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_OBFS_MIN_PACKET_SIZE)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_OBFS_MAX_PACKET_SIZE)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_REALM_IP_VERSION)!!.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        }
        findPreference<EditTextPreference>(Key.SERVER_REALM_TOKEN)!!.apply {
            summaryProvider = PasswordSummaryProvider
        }
    }

}
