package sd2526.trab.clients.java;

import java.net.URI;

import sd2526.trab.api.java.Users;
import sd2526.trab.clients.grpc.GrpcUsersClient;
import sd2526.trab.clients.rest.RestUsersClient;

public class UsersClientFactory extends AbstractClientFactory<Users> {

    public UsersClientFactory() {
        super(Users.SERVICE_NAME);
    }

    @Override
    Users createRestClient(URI serverURI) {
        return new RestUsersClient(serverURI);
    }
    
    @Override
    Users createGrpcClient(URI serverURI) {
        return new GrpcUsersClient(serverURI);
    }
}
