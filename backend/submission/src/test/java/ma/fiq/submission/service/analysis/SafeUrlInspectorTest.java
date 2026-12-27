package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SafeUrlInspectorTest {
    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.0.0.5", "172.16.4.1", "192.168.1.1", "169.254.169.254", "100.64.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255",
        "::1", "fc00::1", "fe80::1", "::ffff:127.0.0.1", "64:ff9b::7f00:1", "2002:7f00:1::"})
    void internalAddressesAreNeverPublic(String ip) throws Exception {
        assertThat(SafeUrlInspector.isPublic(InetAddress.getByName(ip))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"8.8.8.8", "1.1.1.1", "2606:4700:4700::1111"})
    void ordinaryAddressesArePublic(String ip) throws Exception {
        assertThat(SafeUrlInspector.isPublic(InetAddress.getByName(ip))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1/admin", "localhost/", "2130706433/", "169.254.169.254/latest/meta-data", "user@127.0.0.1/", "example.com:6379/"})
    void theyAreBlockedBeforeAnyConnection(String url) {
        var trail = new SafeUrlInspector().follow(url);
        assertThat(trail.blocked()).isTrue();
        assertThat(trail.hosts()).isEmpty();
    }
}
