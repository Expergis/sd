package sd2526.trab.impl.rest.servers;

import java.io.IOException;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

@Provider
public class MessagesVersionFilter implements ContainerRequestFilter, ContainerResponseFilter {

    public static final String HEADER = "X-MESSAGES-VERSION";

    private static final ThreadLocal<Long> versionToSend = new ThreadLocal<>();
    private static final ThreadLocal<Long> versionReceived = new ThreadLocal<>();

    public static void setVersion(long version) {
        versionToSend.set(version);
    }

    public static long getReceivedVersion() {
        Long version = versionReceived.get();
        return version == null ? -1L : version;
    }

    @Override
    public void filter(ContainerRequestContext req) throws IOException {
        versionReceived.set(parseVersion(req.getHeaderString(HEADER)));
    }

    @Override
    public void filter(ContainerRequestContext req, ContainerResponseContext res) throws IOException {
        Long version = versionToSend.get();

        if (version != null)
            res.getHeaders().putSingle(HEADER, Long.toString(version));

        versionToSend.remove();
        versionReceived.remove();
    }

    private static long parseVersion(String value) {
        if (value == null || value.isBlank())
            return -1L;

        try {
            return Long.parseLong(value);
        } catch (Exception ignored) {
            return -1L;
        }
    }
}