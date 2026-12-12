package sd2526.trab.server.rest;

import java.net.UnknownHostException;
import java.util.logging.Logger;

import org.glassfish.jersey.server.ResourceConfig;

import sd2526.trab.api.java.Messages;

public class RestMessagesServer extends AbstractRestServer {
    public static final int PORT = 8080;

    private static final Logger Log = Logger.getLogger(RestMessagesServer.class.getName());

    RestMessagesServer() throws UnknownHostException {
        super(Log, Messages.SERVICE_NAME, PORT);
    }

    @Override
    void registerResources(ResourceConfig config) {
        config.register(RestMessageResource.class);
    }

    public static void main(String[] args) throws Exception {
        //sd2526.trab.server.persistence.Hibernate.getInstance().clearTable(sd2526.trab.api.User.class); //Initialize Hibernate before starting the server, to avoid doing it on the first request and thus having a long delay on that request.
        new RestMessagesServer().start();
    }

}
