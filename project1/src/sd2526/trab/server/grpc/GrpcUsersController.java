package sd2526.trab.server.grpc;

import io.grpc.BindableService;
import io.grpc.ServerServiceDefinition;
import io.grpc.stub.StreamObserver;
import sd2526.trab.api.User;
import sd2526.trab.api.grpc.GrpcUsersGrpc;
import sd2526.trab.api.grpc.UsersProtoBuf.DeleteUserArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.DeleteUserResult;
import sd2526.trab.api.grpc.UsersProtoBuf.GetUserArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.GetUserResult;
import sd2526.trab.api.grpc.UsersProtoBuf.GrpcUser;
import sd2526.trab.api.grpc.UsersProtoBuf.PostUserResult;
import sd2526.trab.api.grpc.UsersProtoBuf.SearchUsersArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.UpdateUserArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.UpdateUserResult;
import sd2526.trab.api.grpc.UsersProtoBuf.UserExistsArgs;
import sd2526.trab.api.grpc.UsersProtoBuf.UserExistsResult;
import sd2526.trab.api.java.Users;
import sd2526.trab.server.java.JavaUsers;
import static sd2526.trab.server.util.DataModelAdaptor.GrpcUser_to_User;
import static sd2526.trab.server.util.DataModelAdaptor.User_to_GrpcUser;

public class GrpcUsersController extends GrpcController implements GrpcUsersGrpc.AsyncService, BindableService {

    private final Users impl;

    public GrpcUsersController(String domain) {
        this.impl = JavaUsers.getInstance(domain);
    }

    @Override
    public final ServerServiceDefinition bindService() {
        return GrpcUsersGrpc.bindService(this);
    }

    public void postUser(GrpcUser user, StreamObserver<PostUserResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.postUser(GrpcUser_to_User(user)),
                (userAddress) -> PostUserResult.newBuilder().setUserAddress(userAddress).build());
    }

    @Override
    public void getUser(GetUserArgs request, StreamObserver<GetUserResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.getUser(request.getName(), request.getPwd()),
                (user) -> GetUserResult.newBuilder().setUser(User_to_GrpcUser(user)).build());
    }

    @Override
    public void updateUser(UpdateUserArgs request, StreamObserver<UpdateUserResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.updateUser(request.getName(), request.getPwd(), GrpcUser_to_User(request.getInfo())),
                (user) -> UpdateUserResult.newBuilder().setUser(User_to_GrpcUser(user)).build());
    }

    @Override
    public void deleteUser(DeleteUserArgs request, StreamObserver<DeleteUserResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.deleteUser(request.getName(), request.getPwd()),
                (user) -> DeleteUserResult.newBuilder().setUser(User_to_GrpcUser(user)).build());
    }

    @Override
    public void searchUsers(SearchUsersArgs request, StreamObserver<GrpcUser> responseObserver) {
        var result = impl.searchUsers(request.getName(), request.getPwd(), request.getQuery());
        if (result.isOK()) {
            for (User user : result.value()) {
                GrpcUser grpcUser = User_to_GrpcUser(user);
                responseObserver.onNext(grpcUser);
            }
            responseObserver.onCompleted();
        } else {
            responseObserver.onError(errorCodeToStatus(result.error()));
        }
    }

    @Override
    public void userExists(UserExistsArgs request, StreamObserver<UserExistsResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.userExists(request.getName()),
                (exists) -> UserExistsResult.newBuilder().setExists(exists).build());
    }
}
