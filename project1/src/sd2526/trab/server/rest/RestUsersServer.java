package sd2526.trab.server.rest;

import java.net.UnknownHostException;
import java.util.logging.Logger;

import org.glassfish.jersey.server.ResourceConfig;

import sd2526.trab.api.java.Users;

public class RestUsersServer extends AbstractRestServer {

	public static final int PORT = 9090;

	private static final Logger Log = Logger.getLogger(RestUsersServer.class.getName());

	RestUsersServer() throws UnknownHostException {
		super( Log, Users.SERVICE_NAME, PORT);
	}
	
	@Override
	void registerResources(ResourceConfig config) {
		config.register(RestUsersResource.class);
	}	
	
	public static void main(String[] args) throws Exception{
		//sd2526.trab.server.persistence.Hibernate.getInstance().clearTable(sd2526.trab.api.User.class); //Initialize Hibernate before starting the server, to avoid doing it on the first request and thus having a long delay on that request.
		new RestUsersServer().start();		
	}

}
