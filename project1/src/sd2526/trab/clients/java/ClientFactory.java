package sd2526.trab.clients.java;

public interface ClientFactory<T> {

	/**
	 * Searches for the contact URI of the service for a given domain and
	 * returns a client of type T.
	 *
	 * @param domain The domain name to discover (e.g., "fcsh.unl.pt").
	 * @return A client proxy (REST or gRPC) for the requested domain service.
	 * @throws RuntimeException If no service instance is discovered within the
	 * predefined timeout (30 seconds).
	 */
	T get(String domain) throws RuntimeException;
}
