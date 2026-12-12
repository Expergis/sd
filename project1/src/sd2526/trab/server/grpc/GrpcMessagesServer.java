package sd2526.trab.server.grpc;

import java.net.InetAddress;
import java.util.logging.Logger;

import io.grpc.Grpc;
import io.grpc.InsecureServerCredentials;
import io.grpc.Server;
import io.grpc.ServerCredentials;
import sd2526.trab.Discovery;
import sd2526.trab.server.util.ServerUtils;

public class GrpcMessagesServer {

    public static final int PORT = 8000;

    private static final String GRPC_CTX = "/grpc";
    private static final String SERVER_BASE_URI = "grpc://%s:%s%s";

    private static final Logger Log = Logger.getLogger(GrpcMessagesServer.class.getName());

    public static void main(String[] args) throws Exception {

        String domain = ServerUtils.getDomain();

        GrpcMessagesController stub = new GrpcMessagesController(domain);
        ServerCredentials cred = InsecureServerCredentials.create();
        Server server = Grpc.newServerBuilderForPort(PORT, cred).addService(stub).build();
        String serverURI = String.format(SERVER_BASE_URI, InetAddress.getLocalHost().getHostAddress(), PORT, GRPC_CTX);

        String service = sd2526.trab.api.java.Messages.SERVICE_NAME;
        Discovery.announce("%s@%s".formatted(service, domain), serverURI);

        Log.info(String.format("Messages gRPC Server ready @ %s\n", serverURI));
        server.start().awaitTermination();
    }

}
