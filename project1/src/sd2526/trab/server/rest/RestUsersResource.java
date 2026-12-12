package sd2526.trab.server.rest;

import java.util.List;
import java.util.logging.Logger;

import sd2526.trab.api.User;
import sd2526.trab.api.java.Users;
import sd2526.trab.api.rest.RestUsers;
import sd2526.trab.server.java.JavaUsers;
import sd2526.trab.server.util.ServerUtils;

public class RestUsersResource extends RestResource implements RestUsers {

	private static final Logger Log = Logger.getLogger(RestUsersResource.class.getName());

	final Users impl;

	public RestUsersResource() {
		this.impl = JavaUsers.getInstance(ServerUtils.getDomain());
	}

	@Override
	public String postUser(User user) {
		Log.info(() -> "postUser : " + user);

		return super.unwrapResultOrThrow( impl.postUser( user ) );
	}

	@Override
	public User getUser(String name, String pwd) {
		Log.info(() -> "getUser : user = " + name);

		return super.unwrapResultOrThrow( impl.getUser(name, pwd));
	}

	@Override
	public User updateUser(String name, String pwd, User user) {
		Log.info(() -> "updateUser : user = " + name + " ; userData = " + user);
		return super.unwrapResultOrThrow( impl.updateUser(name, pwd, user));
	}

	@Override
	public User deleteUser(String name, String pwd) {
		Log.info(() -> "deleteUser : user = " + name);

		return super.unwrapResultOrThrow( impl.deleteUser(name, pwd));
	}

	@Override
	public List<User> searchUsers(String userId, String password,String pattern) {
		Log.info(() -> "searchUsers :userId=" + userId+ "; pattern = " + pattern);

		return super.unwrapResultOrThrow( impl.searchUsers( userId,password,pattern ));
	}

	@Override
	public boolean userExists(String name) {
		Log.info(() -> "userExists : name = " + name);

		return super.unwrapResultOrThrow( impl.userExists( name ) );
	}
}
