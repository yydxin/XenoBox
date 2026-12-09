package io.nekohasekai.sagernet.fmt.hysteria;

import androidx.annotation.NonNull;

import com.esotericsoftware.kryo.io.ByteBufferInput;
import com.esotericsoftware.kryo.io.ByteBufferOutput;

import org.jetbrains.annotations.NotNull;

import io.nekohasekai.sagernet.fmt.AbstractBean;
import io.nekohasekai.sagernet.fmt.KryoConverters;
import io.nekohasekai.sagernet.ktx.NetsKt;
import kotlin.text.StringsKt;

public class HysteriaBean extends AbstractBean {
    public Integer protocolVersion;

    // Use serverPorts instead of serverPort
    public String serverPorts;

    // HY1 & 2

    public String authPayload;
    public String obfuscation;
    public String sni;
    public String caText;
    public Integer uploadMbps;
    public Integer downloadMbps;
    public Boolean allowInsecure;
    public Integer streamReceiveWindow;
    public Integer connectionReceiveWindow;
    public Boolean disableMtuDiscovery;
    public Integer hopInterval;

    // HY2 obfs (version 8): obfsType is "" (auto: salamander when a
    // password is set), "salamander" or "gecko"; the packet sizes only
    // apply to gecko.

    public String obfsType;
    public Integer obfsMinPacketSize;
    public Integer obfsMaxPacketSize;
    public Integer hopIntervalMax;
    public String bbrProfile;
    public Boolean disableChromeParrot;

    // HY2 realm (NAT rendezvous), version 8

    public String realmServerUrl;
    public String realmToken;
    public String realmId;
    public String realmStunServers;
    public Integer realmIpVersion;

    // TLS extras shared with the other TLS beans (version 8)

    public Boolean tlsFragment;
    public Boolean tlsRecordFragment;
    public String certPublicKeySha256;
    public Boolean enableECH;
    public String echConfig;
    public String echQueryServerName;

    // HY1

    public String alpn;

    public static final int TYPE_NONE = 0;
    public static final int TYPE_STRING = 1;
    public static final int TYPE_BASE64 = 2;
    public Integer authPayloadType;

    public static final int PROTOCOL_UDP = 0;
    public static final int PROTOCOL_FAKETCP = 1;
    public static final int PROTOCOL_WECHAT_VIDEO = 2;
    public Integer protocol;

    @Override
    public boolean canMapping() {
        return protocol != PROTOCOL_FAKETCP;
    }

    @Override
    public void initializeDefaultValues() {
        super.initializeDefaultValues();
        if (protocolVersion == null) protocolVersion = 2;

        if (authPayloadType == null) authPayloadType = TYPE_NONE;
        if (authPayload == null) authPayload = "";
        if (protocol == null) protocol = PROTOCOL_UDP;
        if (obfuscation == null) obfuscation = "";
        if (sni == null) sni = "";
        if (alpn == null) alpn = "";
        if (caText == null) caText = "";
        if (allowInsecure == null) allowInsecure = false;

        if (protocolVersion == 1) {
            if (uploadMbps == null) uploadMbps = 10;
            if (downloadMbps == null) downloadMbps = 50;
        } else {
            if (uploadMbps == null) uploadMbps = 0;
            if (downloadMbps == null) downloadMbps = 0;
        }

        if (streamReceiveWindow == null) streamReceiveWindow = 0;
        if (connectionReceiveWindow == null) connectionReceiveWindow = 0;
        if (disableMtuDiscovery == null) disableMtuDiscovery = false;
        if (hopInterval == null) hopInterval = 10;
        if (serverPorts == null) serverPorts = "443";

        if (obfsType == null) obfsType = "";
        if (obfsMinPacketSize == null) obfsMinPacketSize = 0;
        if (obfsMaxPacketSize == null) obfsMaxPacketSize = 0;
        if (hopIntervalMax == null) hopIntervalMax = 0;
        if (bbrProfile == null) bbrProfile = "";
        if (disableChromeParrot == null) disableChromeParrot = false;
        if (realmServerUrl == null) realmServerUrl = "";
        if (realmToken == null) realmToken = "";
        if (realmId == null) realmId = "";
        if (realmStunServers == null) realmStunServers = "";
        if (realmIpVersion == null) realmIpVersion = 0;
        if (tlsFragment == null) tlsFragment = false;
        if (tlsRecordFragment == null) tlsRecordFragment = false;
        if (certPublicKeySha256 == null) certPublicKeySha256 = "";
        if (enableECH == null) enableECH = false;
        if (echConfig == null) echConfig = "";
        if (echQueryServerName == null) echQueryServerName = "";
    }

    @Override
    public void serialize(ByteBufferOutput output) {
        output.writeInt(8);
        super.serialize(output);

        output.writeInt(protocolVersion);

        output.writeInt(authPayloadType);
        output.writeString(authPayload);
        output.writeInt(protocol);
        output.writeString(obfuscation);
        output.writeString(sni);
        output.writeString(alpn);

        output.writeInt(uploadMbps);
        output.writeInt(downloadMbps);
        output.writeBoolean(allowInsecure);

        output.writeString(caText);
        output.writeInt(streamReceiveWindow);
        output.writeInt(connectionReceiveWindow);
        output.writeBoolean(disableMtuDiscovery);
        output.writeInt(hopInterval);
        output.writeString(serverPorts);

        // version 8 appends (old payloads end at serverPorts);
        // null-safe like SubscriptionBean: a bean whose defaults were
        // never initialized must still serialize.
        output.writeString(obfsType);
        output.writeInt(obfsMinPacketSize == null ? 0 : obfsMinPacketSize);
        output.writeInt(obfsMaxPacketSize == null ? 0 : obfsMaxPacketSize);
        output.writeInt(hopIntervalMax == null ? 0 : hopIntervalMax);
        output.writeString(bbrProfile);
        output.writeBoolean(disableChromeParrot != null && disableChromeParrot);
        output.writeString(realmServerUrl);
        output.writeString(realmToken);
        output.writeString(realmId);
        output.writeString(realmStunServers);
        output.writeInt(realmIpVersion == null ? 0 : realmIpVersion);
        output.writeBoolean(tlsFragment != null && tlsFragment);
        output.writeBoolean(tlsRecordFragment != null && tlsRecordFragment);
        output.writeString(certPublicKeySha256);
        output.writeBoolean(enableECH != null && enableECH);
        output.writeString(echConfig);
        output.writeString(echQueryServerName);
    }

    @Override
    public void deserialize(ByteBufferInput input) {
        int version = input.readInt();
        super.deserialize(input);
        if (version >= 7) {
            protocolVersion = input.readInt();
        } else {
            protocolVersion = 1;
        }
        authPayloadType = input.readInt();
        authPayload = input.readString();
        if (version >= 3) {
            protocol = input.readInt();
        }
        obfuscation = input.readString();
        sni = input.readString();
        if (version >= 2) {
            alpn = input.readString();
        }
        uploadMbps = input.readInt();
        downloadMbps = input.readInt();
        allowInsecure = input.readBoolean();
        if (version >= 1) {
            caText = input.readString();
            streamReceiveWindow = input.readInt();
            connectionReceiveWindow = input.readInt();
            if (version != 4) disableMtuDiscovery = input.readBoolean(); // note: skip 4
        }
        if (version >= 5) {
            hopInterval = input.readInt();
        }
        if (version >= 6) {
            serverPorts = input.readString();
        } else {
            // old update to new
            if (HysteriaFmtKt.isMultiPort(serverAddress)) {
                serverPorts = StringsKt.substringAfterLast(serverAddress, ":", serverAddress);
                serverAddress = StringsKt.substringBeforeLast(serverAddress, ":", serverAddress);
            } else {
                serverPorts = serverPort.toString();
            }
        }
        if (version >= 8) {
            obfsType = input.readString();
            obfsMinPacketSize = input.readInt();
            obfsMaxPacketSize = input.readInt();
            hopIntervalMax = input.readInt();
            bbrProfile = input.readString();
            disableChromeParrot = input.readBoolean();
            realmServerUrl = input.readString();
            realmToken = input.readString();
            realmId = input.readString();
            realmStunServers = input.readString();
            realmIpVersion = input.readInt();
            tlsFragment = input.readBoolean();
            tlsRecordFragment = input.readBoolean();
            certPublicKeySha256 = input.readString();
            enableECH = input.readBoolean();
            echConfig = input.readString();
            echQueryServerName = input.readString();
        }
    }

    @Override
    public String displayAddress() {
        return NetsKt.wrapIPV6Host(serverAddress) + ":" + serverPorts;
    }

    @Override
    public boolean canTCPing() {
        return false;
    }

    @NotNull
    @Override
    public HysteriaBean clone() {
        return KryoConverters.deserialize(new HysteriaBean(), KryoConverters.serialize(this));
    }

    public static final Creator<HysteriaBean> CREATOR = new CREATOR<HysteriaBean>() {
        @NonNull
        @Override
        public HysteriaBean newInstance() {
            return new HysteriaBean();
        }

        @Override
        public HysteriaBean[] newArray(int size) {
            return new HysteriaBean[size];
        }
    };
}
