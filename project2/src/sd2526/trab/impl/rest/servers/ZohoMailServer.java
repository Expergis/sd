package sd2526.trab.impl.rest.servers;

import java.util.logging.Logger;

import org.glassfish.jersey.server.ResourceConfig;

import sd2526.trab.api.java.Messages;
import sd2526.trab.impl.external.Zoho;

public class ZohoMailServer extends AbstractRestServer {

    public static final int PORT = 5678;

    private static Logger Log = Logger.getLogger(ZohoMailServer.class.getName());

    ZohoMailServer(String[] args) {
        super(Log, Messages.SERVICE_NAME, PORT);
        final String CLIENT_ID = args[1];
        final String CLIENT_SECRET = args[2];
        final String REFRESH_TOKEN = args[3];
        

        Log.info("[ZOHO-SERVER] Validating credentials...\n" +
                           "CLIENT_ID: " + (nullOrBlank(CLIENT_ID) ? "SET" : "MISSING") + "\n" +
                           "CLIENT_SECRET: " + (CLIENT_SECRET != null ? "SET" : "MISSING") + "\n" +
                           "REFRESH_TOKEN: " + (REFRESH_TOKEN != null ? "SET" : "MISSING"));
        // Ensure strings aren't blank
        if (nullOrBlank(CLIENT_ID) || nullOrBlank(CLIENT_SECRET) || nullOrBlank(REFRESH_TOKEN)) {
            throw new IllegalStateException("CRITICAL ERROR: Environment variables missing!");
        }
        Zoho.initialize(CLIENT_ID, CLIENT_SECRET, REFRESH_TOKEN);
    }

    @Override
    void registerResources(ResourceConfig config) {
        config.register(ZohoMailResource.class);
    }

    private static boolean nullOrBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public static void main(String[] args) {
        
        new ZohoMailServer(args).start();
    }
}
