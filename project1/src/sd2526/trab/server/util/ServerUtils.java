package sd2526.trab.server.util;

import java.net.InetAddress;
import java.util.logging.Logger;

public class ServerUtils {

    private static final Logger Log = Logger.getLogger(ServerUtils.class.getName());

    /**
     * Dynamically determines the domain from the local host name.
     * Example: "users0.ourorg" -> "ourorg"
     */
    public static String getDomain() {
        try {
            String fullName = InetAddress.getLocalHost().getHostName();
            return fullName.contains(".") ? fullName.substring(fullName.indexOf(".") + 1) : fullName;
        } catch (Exception e) {
            Log.severe("ERROR: Unable to determine local domain.");
            throw new RuntimeException(e);
        }
    }
}