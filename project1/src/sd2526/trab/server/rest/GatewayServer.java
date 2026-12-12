package sd2526.trab.server.rest;

import java.net.UnknownHostException;
import java.util.logging.Logger;

import org.glassfish.jersey.server.ResourceConfig;

public class GatewayServer extends AbstractRestServer {
    private static final String SERVICE_NAME = "gateway";
    public static final int PORT = 7000;

    private static final Logger Log = Logger.getLogger(GatewayServer.class.getName());

    public GatewayServer() throws UnknownHostException {
        super(Log,SERVICE_NAME, PORT);
    }

    @Override
    void registerResources(ResourceConfig config) {
        config.register(GatewayUsersResource.class);
        config.register(GatewayMessagesResource.class);
    }

    public static void main(String[] args) throws Exception {
        new GatewayServer().start();
    }
    
}
