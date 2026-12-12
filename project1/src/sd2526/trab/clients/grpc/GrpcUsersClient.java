package sd2526.trab.clients.grpc;

import java.net.URI;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.logging.Logger;

import sd2526.trab.api.User;
import sd2526.trab.api.grpc.GrpcUsersGrpc;
import sd2526.trab.api.grpc.UsersProtoBuf.DeleteUserArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.DeleteUserResult;
import sd2526.trab.api.grpc.UsersProtoBuf.GetUserArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.GetUserResult;
import sd2526.trab.api.grpc.UsersProtoBuf.GrpcUser;
import sd2526.trab.api.grpc.UsersProtoBuf.SearchUsersArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.UpdateUserArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.UpdateUserResult;
import sd2526.trab.api.grpc.UsersProtoBuf.UserExistsArgs;

import sd2526.trab.api.java.Result;
import sd2526.trab.api.java.Users;
import sd2526.trab.server.util.DataModelAdaptor;

public class GrpcUsersClient extends GrpcClient implements Users {

    private static final Logger Log = Logger.getLogger(GrpcUsersClient.class.getName());

    final GrpcUsersGrpc.GrpcUsersBlockingStub stub;

    public GrpcUsersClient(URI serverURI) {
        super(serverURI, Log);

        stub = GrpcUsersGrpc.newBlockingStub(channel);
    }

    @Override
    public Result<String> postUser(User user) {
        return super.processResponse(() -> stub.postUser(DataModelAdaptor.User_to_GrpcUser(user)).getUserAddress());
    }

    @Override
    public Result<User> getUser(String userId, String password) {
        GetUserResult res = stub.getUser(GetUserArgs.newBuilder()
                .setName(userId).setPwd(password)
                .build());

        return super.processResponse(() -> DataModelAdaptor.GrpcUser_to_User(res.getUser()));
    }

    @Override
    public Result<User> updateUser(String userId, String pwd, User user) {
        UpdateUserResult res = stub.updateUser(UpdateUserArgs.newBuilder()
                .setName(userId)
                .setPwd(pwd)
                .setInfo(DataModelAdaptor.User_to_GrpcUser(user))
                .build());
        return super.processResponse(() -> DataModelAdaptor.GrpcUser_to_User(res.getUser()));
    }

    @Override
    public Result<User> deleteUser(String userId, String pwd) {
        DeleteUserResult res = stub.deleteUser(DeleteUserArgs.newBuilder()
                .setName(userId)
                .setPwd(pwd)
                .build());
        return super.processResponse(() -> DataModelAdaptor.GrpcUser_to_User(res.getUser()));
    }

    @Override
    public Result<List<User>> searchUsers(String userId, String password, String pattern) {
        return super.processResponse(() -> {
            Iterator<GrpcUser> iterator = stub.searchUsers(SearchUsersArgs.newBuilder()
                    .setName(userId)
                    .setPwd(password)
                    .setQuery(pattern)
                    .build());

            List<User> users = new ArrayList<>();
            iterator.forEachRemaining(grpcUser
                    -> users.add(DataModelAdaptor.GrpcUser_to_User(grpcUser))
            );

            return users;
        });
    }

    @Override
    public Result<Boolean> userExists(String name) {
        UserExistsArgs args = UserExistsArgs.newBuilder()
                .setName(name)
                .build();

        return super.processResponse(() -> stub.userExists(args).getExists());
    }

}
