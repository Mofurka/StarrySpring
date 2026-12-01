package irden.space.proxy.application;


import irden.space.proxy.application.runtime.RuntimePacketReader;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "proxy")
public class ProxyServerProperties {

    private String listenHost = "0.0.0.0";
    private int listenPort = 21025;

    private String upstreamHost = "127.0.0.1";
    private int upstreamPort = 21026;

    private long sessionIdleTimeoutMillis = 15_000;

    private boolean tcpKeepAlive = true;
    private int tcpKeepAliveIdleSeconds = 30;
    private int tcpKeepAliveIntervalSeconds = 10;
    private int tcpKeepAliveProbes = 3;


    private int maxPacketPayloadBytes = RuntimePacketReader.DEFAULT_MAX_PAYLOAD_SIZE_BYTES;

    public String getListenHost() {
        return listenHost;
    }

    public void setListenHost(String listenHost) {
        this.listenHost = listenHost;
    }

    public int getListenPort() {
        return listenPort;
    }

    public void setListenPort(int listenPort) {
        this.listenPort = listenPort;
    }

    public String getUpstreamHost() {
        return upstreamHost;
    }

    public void setUpstreamHost(String upstreamHost) {
        this.upstreamHost = upstreamHost;
    }

    public int getUpstreamPort() {
        return upstreamPort;
    }

    public void setUpstreamPort(int upstreamPort) {
        this.upstreamPort = upstreamPort;
    }

    public long getSessionIdleTimeoutMillis() {
        return sessionIdleTimeoutMillis;
    }

    public void setSessionIdleTimeoutMillis(long sessionIdleTimeoutMillis) {
        this.sessionIdleTimeoutMillis = sessionIdleTimeoutMillis;
    }

    public boolean isTcpKeepAlive() {
        return tcpKeepAlive;
    }

    public void setTcpKeepAlive(boolean tcpKeepAlive) {
        this.tcpKeepAlive = tcpKeepAlive;
    }

    public int getTcpKeepAliveIdleSeconds() {
        return tcpKeepAliveIdleSeconds;
    }

    public void setTcpKeepAliveIdleSeconds(int tcpKeepAliveIdleSeconds) {
        this.tcpKeepAliveIdleSeconds = tcpKeepAliveIdleSeconds;
    }

    public int getTcpKeepAliveIntervalSeconds() {
        return tcpKeepAliveIntervalSeconds;
    }

    public void setTcpKeepAliveIntervalSeconds(int tcpKeepAliveIntervalSeconds) {
        this.tcpKeepAliveIntervalSeconds = tcpKeepAliveIntervalSeconds;
    }

    public int getTcpKeepAliveProbes() {
        return tcpKeepAliveProbes;
    }

    public void setTcpKeepAliveProbes(int tcpKeepAliveProbes) {
        this.tcpKeepAliveProbes = tcpKeepAliveProbes;
    }

    public int getMaxPacketPayloadBytes() {
        return maxPacketPayloadBytes;
    }

    public void setMaxPacketPayloadBytes(int maxPacketPayloadBytes) {
        this.maxPacketPayloadBytes = maxPacketPayloadBytes;
    }

    @Override
    public String toString() {
        return "ProxyServerProperties{" +
                "listenHost='" + listenHost + '\'' +
                ", listenPort=" + listenPort +
                ", upstreamHost='" + upstreamHost + '\'' +
                ", upstreamPort=" + upstreamPort +
                ", sessionIdleTimeoutMillis=" + sessionIdleTimeoutMillis +
                ", tcpKeepAlive=" + tcpKeepAlive +
                ", tcpKeepAliveIdleSeconds=" + tcpKeepAliveIdleSeconds +
                ", tcpKeepAliveIntervalSeconds=" + tcpKeepAliveIntervalSeconds +
                ", tcpKeepAliveProbes=" + tcpKeepAliveProbes +
                ", maxPacketPayloadBytes=" + maxPacketPayloadBytes +
                '}';
    }
}
