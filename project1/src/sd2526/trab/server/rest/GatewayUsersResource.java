package sd2526.trab.server.rest;

import java.util.List;
import java.util.logging.Logger;

import jakarta.ws.rs.WebApplicationException;
import sd2526.trab.api.User;
import sd2526.trab.api.java.Users;
import sd2526.trab.api.rest.RestUsers;
import sd2526.trab.clients.java.UsersClientFactory;
import sd2526.trab.server.util.ServerUtils;

import static jakarta.ws.rs.core.Response.Status.SERVICE_UNAVAILABLE;

public class GatewayUsersResource extends RestResource implements RestUsers {

    private static Logger Log = Logger.getLogger(GatewayUsersResource.class.getName());

    
    private Users userClient;
    private String localDomain;

    public GatewayUsersResource() {
        

    // Lazy initialization of the user client to ensure we have the domain information when we create it
	}
    private Users getUserClient() {
            if (this.userClient == null) {
                this.localDomain = ServerUtils.getDomain();
                this.userClient = new UsersClientFactory().get(this.localDomain);
            }
            return this.userClient;
    }

    @Override
    public String postUser(User user) {
        Log.info(() -> "postUser : " + user);
        // 4. Use the helper method instead of the direct variable
        return super.unwrapResultOrThrow(getUserClient().postUser(user));
    }

    @Override
    public User getUser(String name, String pwd) {
        Log.info(() -> "getUser : user = " + name);
        return super.unwrapResultOrThrow(getUserClient().getUser(name, pwd));
    }

    @Override
    public User updateUser(String name, String pwd, User user) {
        Log.info(() -> "updateUser : user = " + name + " ; userData = " + user);
        return super.unwrapResultOrThrow(getUserClient().updateUser(name, pwd, user));
    }

    @Override
    public User deleteUser(String name, String pwd) {
        Log.info(() -> "deleteUser : user = " + name);
        return super.unwrapResultOrThrow(getUserClient().deleteUser(name, pwd));
    }

    @Override
    public List<User> searchUsers(String userId, String password, String pattern) {
        Log.info(() -> "searchUsers :userId=" + userId + "; pattern = " + pattern);
        return super.unwrapResultOrThrow(getUserClient().searchUsers(userId, password, pattern));
    }
	@Override
	public boolean userExists(String name) {
		Log.info(() -> "userExists : user = " + name);
		return super.unwrapResultOrThrow(getUserClient().userExists(name));
	}
}