package sd2526.trab.impl.rest.servers;

import java.util.logging.Logger;

import org.glassfish.jersey.server.ResourceConfig;

import sd2526.trab.api.java.Messages;
import sd2526.trab.impl.java.servers.JavaMessages;
import sd2526.trab.impl.java.servers.JavaMessages;

public class RestMessagesServer extends AbstractRestServer {
	public static final int PORT = 4567;
	
	private static Logger Log = Logger.getLogger(RestMessagesServer.class.getName());

	private static boolean replicated = false;

	RestMessagesServer() {
		super(Log, Messages.SERVICE_NAME, PORT);
	}

	@Override
	void registerResources(ResourceConfig config) {
		JavaMessages.getInstance(replicated); // starts Kafka replicator early

		config.register(RestMessagesResource.class);

		if(replicated)
			config.register(MessagesVersionFilter.class);
	}

	public static void main(String[] args) {
		replicated = args.length > 0 && args[0].equalsIgnoreCase("replicated");
		new RestMessagesServer().start();
	}
}