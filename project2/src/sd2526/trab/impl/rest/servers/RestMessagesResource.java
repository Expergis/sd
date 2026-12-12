package sd2526.trab.impl.rest.servers;

import java.util.List;

import jakarta.inject.Singleton;
import jakarta.ws.rs.Path;
import sd2526.trab.api.Message;
import sd2526.trab.api.java.Messages;
import sd2526.trab.api.rest.RestMessages;
import sd2526.trab.impl.api.java.AdminMessages;
import sd2526.trab.impl.api.rest.RestAdminMessages;
import sd2526.trab.impl.java.clients.Clients;
import sd2526.trab.impl.java.servers.JavaMessages;
import sd2526.trab.impl.replication.SyncPoint;

@Path(RestMessages.PATH)
@Singleton
public class RestMessagesResource extends RestResource implements RestMessages, RestAdminMessages {
	
	boolean isGateway = false;
	
	Messages impl;

	synchronized Messages impl() {
		if( impl == null )
			impl = isGateway ? Clients.MessagesClient.get() : JavaMessages.getInstance();	
		return impl;
	}

	public RestMessagesResource() {
		this(false);
	}

	RestMessagesResource(boolean gw) {	
		isGateway = gw;
	}

	private boolean notReplicatedMessagesServer() {
		return isGateway || !JavaMessages.isReplicatedMode();
	}

    private void waitForClientVersion() {
		if (notReplicatedMessagesServer())
			return;

        long clientVersion = MessagesVersionFilter.getReceivedVersion();
        SyncPoint.getSyncPoint().waitForVersion(clientVersion);
    }

    private void setCurrentVersionHeader() {
		if (notReplicatedMessagesServer())
			return;

        MessagesVersionFilter.setVersion(SyncPoint.getSyncPoint().version());
    }
	
	@Override
	public String postMessage(String pwd, Message msg) {
		String res = super.resultOrThrow( impl().postMessage(pwd, msg));
        setCurrentVersionHeader();
        return res;
	}
	
	@Override
	public Message getMessage(String name, String mid, String pwd) {
        waitForClientVersion();
		Message res = super.resultOrThrow( impl().getInboxMessage(name, mid, pwd));
        setCurrentVersionHeader();
        return res;
	}
	
	@Override
	public List<String> getMessages(String name, String pwd, String query) {
        waitForClientVersion();

        List<String> res;

		if( query != null && ! query.isEmpty() )
			res = super.resultOrThrow( impl().searchInbox(name, pwd, query));
		else
			res = super.resultOrThrow(impl().getAllInboxMessages(name, pwd));		
        
        setCurrentVersionHeader();
        return res;
	}
	
	@Override
	public void removeFromUserInbox(String name, String mid, String pwd) {
		super.resultOrThrow( impl().removeInboxMessage(name, mid, pwd) );
        setCurrentVersionHeader();
	}
	
	@Override
	public void deleteMessage(String name, String mid, String pwd) {
		super.resultOrThrow( impl().deleteMessage(name, mid, pwd));
        setCurrentVersionHeader();
	}

	@Override
	public void remotePostMessage(Message m) {
		super.resultOrThrow( ((AdminMessages)impl()).remotePostMessage(m));
        setCurrentVersionHeader();
	}

	@Override
	public void remoteDeleteMessage(String mid) {
		super.resultOrThrow( ((AdminMessages)impl()).remoteDeleteMessage(mid));
        setCurrentVersionHeader();
	}

	@Override
	public void remoteDeleteUserInbox(String name) {
		super.resultOrThrow( ((AdminMessages)impl()).remoteDeleteUserInbox(name));
        setCurrentVersionHeader();
	}
}