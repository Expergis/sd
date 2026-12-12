package sd2526.trab.server.rest;

import java.util.List;
import java.util.logging.Logger;

import sd2526.trab.api.Message;
import sd2526.trab.api.java.Messages;
import sd2526.trab.api.rest.RestMessages;
import sd2526.trab.server.java.JavaMessages;
import sd2526.trab.server.util.ServerUtils;

public class RestMessageResource extends RestResource implements RestMessages {

    private static Logger Log = Logger.getLogger(RestMessageResource.class.getName());

    final Messages impl;

    public RestMessageResource() {
        this.impl = JavaMessages.getInstance(ServerUtils.getDomain());
    }

    @Override
    public String postMessage(String pwd, Message msg) {
        Log.info(() -> "postMessage: msg=" + msg);
        return super.unwrapResultOrThrow(impl.postMessage(pwd, msg));
    }

    @Override
    public Message getMessage(String name, String mid, String pwd) {
        Log.info(() -> "getMessage: name=" + name+ " mId=" + mid);
        return super.unwrapResultOrThrow(impl.getInboxMessage(name, mid, pwd));
    }


    @Override
    public List<String> getMessages(String name, String pwd, String query) {
        Log.info(() -> "getMessages: name=" + name+ " query="+query);
        return super.unwrapResultOrThrow(impl.searchInbox(name, pwd, query));
    }

    @Override
    public void removeFromUserInbox(String name, String mid, String pwd) {
        Log.info(() -> "removeFromUserInbox: name=" + name+ " mid="+mid);
        super.unwrapResultOrThrow(impl.removeInboxMessage(name, mid, pwd));
    }
    @Override
    public void deleteMessage(String name, String mid, String pwd) {
        Log.info(() -> "deleteMessage: name=" + name+ " mid="+mid);
        super.unwrapResultOrThrow(impl.deleteMessage(name, mid, pwd));
    }

    @Override
    public boolean messageExists(String mid) {
        Log.info(() -> "messageExists : mid = " + mid);

        return super.unwrapResultOrThrow( impl.messageExists( mid ) );
    }
}
