package sd2526.trab.clients.java;

import java.net.URI;

import sd2526.trab.api.java.Messages;
import sd2526.trab.clients.grpc.GrpcMessagesClient;
import sd2526.trab.clients.rest.RestMessagesClient;

public class MessagesClientFactory extends AbstractClientFactory<Messages> {

    public MessagesClientFactory() {
        super(Messages.SERVICE_NAME);
    }

    @Override
    Messages createRestClient(URI serverURI) {
        return new RestMessagesClient(serverURI);
    }

    @Override
    Messages createGrpcClient(URI serverURI) {
        return new GrpcMessagesClient(serverURI);
    }
}
