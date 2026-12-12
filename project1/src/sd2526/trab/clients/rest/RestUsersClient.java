package sd2526.trab.clients.rest;

import java.net.URI;
import java.util.List;
import java.util.logging.Logger;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.GenericType;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import sd2526.trab.api.User;
import sd2526.trab.api.java.Result;
import sd2526.trab.api.java.Users;
import sd2526.trab.api.rest.RestUsers;

public class RestUsersClient extends RestClient implements Users {

    private static final Logger Log = Logger.getLogger(RestUsersClient.class.getName());

    public RestUsersClient(URI serverURI) {
        super(serverURI, Log);

        target = super.target.path(RestUsers.PATH);
    }

    public Result<String> postUser(User user) {
        return super.reTry(() -> doPostUser(user));
    }

    public Result<User> getUser(String userId, String pwd) {
        return super.reTry(() -> doGetUser(userId, pwd));
    }

    private Result<String> doPostUser(User user) {
        Response r = target.request()
                .accept(MediaType.APPLICATION_JSON)
                .post(Entity.entity(user, MediaType.APPLICATION_JSON));

        return super.processResponse(r, String.class);
    }

    private Result<User> doGetUser(String userId, String pwd) {
        Response r = target.path(userId)
                .queryParam(RestUsers.PWD, pwd).request()
                .accept(MediaType.APPLICATION_JSON)
                .get();

        return super.processResponse(r, User.class);
    }

    public Result<User> updateUser(String userId, String password, User user) {
        Response r = target.path(userId)
                .queryParam(RestUsers.PWD, password).request()
                .accept(MediaType.APPLICATION_JSON)
                .put(Entity.entity(user, MediaType.APPLICATION_JSON));
        return super.processResponse(r, User.class);
    }

    public Result<User> deleteUser(String userId, String password) {
        Response r = target.path(userId)
                .queryParam(RestUsers.PWD, password).request()
                .accept(MediaType.APPLICATION_JSON)
                .delete();
        return super.processResponse(r, User.class);
    }

    public Result<List<User>> searchUsers(String userId, String password, String pattern) {
        Response r = target.path("/")
                .queryParam(RestUsers.NAME, userId) 
                .queryParam(RestUsers.PWD, password) 
                .queryParam(RestUsers.QUERY, pattern)
                .request()
                .accept(MediaType.APPLICATION_JSON)
                .get();

        return super.processResponse(r, new GenericType<List<User>>() {
        });
    }

    @Override
    public Result<Boolean> userExists(String name) {
        return super.reTry(() -> {
            Response r = target.path(name)
                    .path("exists") // Results in /users/{name}/exists
                    .request()
                    .accept(MediaType.APPLICATION_JSON)
                    .get();

            return super.processResponse(r, Boolean.class);
        });
    }
}
