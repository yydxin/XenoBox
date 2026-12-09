package moe.matsuri.nb4a.proxy.anytls;

import androidx.annotation.NonNull;

import com.esotericsoftware.kryo.io.ByteBufferInput;
import com.esotericsoftware.kryo.io.ByteBufferOutput;

import org.jetbrains.annotations.NotNull;

import io.nekohasekai.sagernet.fmt.AbstractBean;
import io.nekohasekai.sagernet.fmt.KryoConverters;

public class AnyTLSBean extends AbstractBean {

    public static final Creator<AnyTLSBean> CREATOR = new CREATOR<AnyTLSBean>() {
        @NonNull
        @Override
        public AnyTLSBean newInstance() {
            return new AnyTLSBean();
        }

        @Override
        public AnyTLSBean[] newArray(int size) {
            return new AnyTLSBean[size];
        }
    };
    public String password;
    public String sni;
    public String alpn;
    public String certificates;
    public String utlsFingerprint;
    public Boolean allowInsecure;
    // In sing-box, this seemed can be used with REALITY.
    // But even mihomo appended many options, it still not provide REALITY.
    // https://github.com/anytls/anytls-go/blob/4636d90462fa21a510420512d7706a9acf69c7b9/docs/faq.md?plain=1#L25-L37

    public String echConfig;

    // TLS extras (version 1). Before version 1, a non-blank echConfig was
    // the only ECH signal; initializeDefaultValues upgrades such legacy
    // data by turning enableECH on when it was never stored.
    public Boolean enableECH;
    public String echQueryServerName;
    public Boolean tlsFragment;
    public Boolean tlsRecordFragment;
    public String certPublicKeySha256;

    @Override
    public void initializeDefaultValues() {
        super.initializeDefaultValues();
        if (password == null) password = "";
        if (sni == null) sni = "";
        if (alpn == null) alpn = "";
        if (certificates == null) certificates = "";
        if (utlsFingerprint == null) utlsFingerprint = "";
        if (allowInsecure == null) allowInsecure = false;
        if (echConfig == null) echConfig = "";
        if (enableECH == null) enableECH = !echConfig.isEmpty();
        if (echQueryServerName == null) echQueryServerName = "";
        if (tlsFragment == null) tlsFragment = false;
        if (tlsRecordFragment == null) tlsRecordFragment = false;
        if (certPublicKeySha256 == null) certPublicKeySha256 = "";
    }

    @Override
    public void serialize(ByteBufferOutput output) {
        output.writeInt(1);
        super.serialize(output);
        output.writeString(password);
        output.writeString(sni);
        output.writeString(alpn);
        output.writeString(certificates);
        output.writeString(utlsFingerprint);
        output.writeBoolean(allowInsecure);
        output.writeString(echConfig);

        // version 1 appends (old payloads end at echConfig); null-safe
        // like SubscriptionBean for beans whose defaults were never
        // initialized.
        output.writeBoolean(enableECH != null && enableECH);
        output.writeString(echQueryServerName);
        output.writeBoolean(tlsFragment != null && tlsFragment);
        output.writeBoolean(tlsRecordFragment != null && tlsRecordFragment);
        output.writeString(certPublicKeySha256);
    }

    @Override
    public void deserialize(ByteBufferInput input) {
        int version = input.readInt();
        super.deserialize(input);
        password = input.readString();
        sni = input.readString();
        alpn = input.readString();
        certificates = input.readString();
        utlsFingerprint = input.readString();
        allowInsecure = input.readBoolean();
        echConfig = input.readString();
        if (version >= 1) {
            enableECH = input.readBoolean();
            echQueryServerName = input.readString();
            tlsFragment = input.readBoolean();
            tlsRecordFragment = input.readBoolean();
            certPublicKeySha256 = input.readString();
        }
    }

    @NotNull
    @Override
    public AnyTLSBean clone() {
        return KryoConverters.deserialize(new AnyTLSBean(), KryoConverters.serialize(this));
    }
}