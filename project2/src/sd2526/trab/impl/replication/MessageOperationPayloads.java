package sd2526.trab.impl.replication;

import sd2526.trab.api.Message;

public class MessageOperationPayloads {
    public record PostMessage(String pwd, Message msg) {}

    public record RemoveInboxMessage(String name, String mid, String pwd) {}

    public record DeleteMessage(String name, String mid, String pwd) {}

    public record RemotePostMessage(Message msg) {}

    public record RemoteDeleteMessage(String mid) {}

    public record RemoteDeleteUserInbox(String name) {}
}