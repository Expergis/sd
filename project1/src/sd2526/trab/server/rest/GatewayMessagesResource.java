package sd2526.trab.server.rest;

import java.util.List;
import java.util.logging.Logger;

import jakarta.ws.rs.WebApplicationException;
import sd2526.trab.api.Message;
import sd2526.trab.api.java.Messages;
import sd2526.trab.api.rest.RestMessages;
import sd2526.trab.clients.java.MessagesClientFactory;
import sd2526.trab.server.util.ServerUtils;

import static jakarta.ws.rs.core.Response.Status.SERVICE_UNAVAILABLE;

public class GatewayMessagesResource extends RestResource implements RestMessages{

    String localDomain;

    private static Logger Log = Logger.getLogger(GatewayMessagesResource.class.getName());

    private Messages messageClient;

    public GatewayMessagesResource() {
        
    }

    private Messages getMessageClient() {
            if (this.messageClient == null) {
                this.localDomain = ServerUtils.getDomain();
                this.messageClient = new MessagesClientFactory().get(this.localDomain);
            }
            return this.messageClient;
    }

    @Override
    public String postMessage(String pwd, Message msg) {
        Log.info(() -> "postMessage: msg=" + msg);
        return super.unwrapResultOrThrow(getMessageClient().postMessage(pwd, msg));
    }

    @Override
    public Message getMessage(String name, String mid, String pwd) {
        Log.info(() -> "getMessage: name=" + name+ " mId=" + mid);
        return super.unwrapResultOrThrow(getMessageClient().getInboxMessage(name, mid, pwd));
    }


    @Override
    public List<String> getMessages(String name, String pwd, String query) {
        Log.info(() -> "getMessages: name=" + name+ " query="+query);
        return super.unwrapResultOrThrow(getMessageClient().searchInbox(name, pwd, query));
    }

    @Override
    public void removeFromUserInbox(String name, String mid, String pwd) {
        Log.info(() -> "removeFromUserInbox: name=" + name+ " mid="+mid);
        super.unwrapResultOrThrow(getMessageClient().removeInboxMessage(name, mid, pwd));
    }
    @Override
    public void deleteMessage(String name, String mid, String pwd) {
        Log.info(() -> "deleteMessage: name=" + name+ " mid="+mid);
        super.unwrapResultOrThrow(getMessageClient().deleteMessage(name, mid, pwd));
    }

    @Override
    public boolean messageExists(String mid) {
        Log.info(() -> "messageExists : message = " + mid);
        return super.unwrapResultOrThrow(getMessageClient().messageExists(mid));
    }

}
