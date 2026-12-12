package sd2526.trab.server.java;

import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import sd2526.trab.api.User;
import sd2526.trab.api.java.Result;
import sd2526.trab.api.java.Result.ErrorCode;
import sd2526.trab.api.java.Users;
import sd2526.trab.server.persistence.Hibernate;

public class JavaUsers implements Users {

    private static final Logger Log = Logger.getLogger(JavaUsers.class.getName());

    private static JavaUsers instance;

    private final String localDomain;
    private final Hibernate hibernate;

    private JavaUsers(String localDomain) {
        this.hibernate = Hibernate.getInstance();
        this.localDomain = localDomain;
    }

    // Create a getter to fetch the instance
    synchronized public static JavaUsers getInstance(String localDomain) {
        if (instance == null)
            instance = new JavaUsers(localDomain);

        return instance;
    }

    @Override
    public Result<String> postUser(User user) {
        Log.info("postUser : " + user);

        // Check if user data is valid
        if (user.getName() == null || user.getPwd() == null || user.getDisplayName() == null
                || user.getDomain() == null) {
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        if (!localDomain.equals(user.getDomain())) {//check domain
            Log.info("User object is not from this domain.");
            return Result.error(ErrorCode.FORBIDDEN);
        }

        try {
            //duplicate users are allowed, post must be idempotent, so if the user already exists we just ignore the error and return ok
            User existing = hibernate.get(User.class, user.getName());
            if (existing != null && existing.compareTo(user) != 0) {
                Log.info("User already exists with different data.");
                return Result.error(ErrorCode.CONFLICT);
            }
            if (existing == null) {
                hibernate.persist(user);
            }
        } catch (Exception e) {
            User checkAgain = hibernate.get(User.class, user.getName());
            if (checkAgain != null) {
                return Result.ok(user.getName() + "@" + user.getDomain());
            }

            e.printStackTrace(); //Most likely the exception is due to the user already existing...

            Log.info("User already exists.");
            return Result.error(ErrorCode.CONFLICT);
        }

        return Result.ok(user.getName() + "@" + user.getDomain());
    }

    @Override
    public Result<User> getUser(String userId, String password) {
        Log.info("getUser : user = " + userId);

        // Check if user is valid
        if (userId == null || password == null) {
            Log.info("UserId or password null.");
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        User user;
        try {
            user = hibernate.get(User.class, userId);
        } catch (Exception e) {
            e.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }

        // Check if user exists and password is correct...
        if (user == null || !user.getPwd().equals(password)) {
            Log.info("User does not exist or Password is incorrect");
            return Result.error(ErrorCode.FORBIDDEN);
        }
        return Result.ok(user);
    }

    @Override
    public Result<User> updateUser(String userId, String password, User user) {
        Log.info("updateUser : userId = " + userId + " ; user = " + user);

        // Validate inputs
        if (user == null) {
            Log.info("Invalid parameters.");
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        Result<User> r = getUser(userId, password);
        if (!r.isOK())
            return Result.error(r);

        User stored = r.value();

        // Only return BAD_REQUEST if a name was provided and it doesn't match the URL
        if (user.getName() != null && !userId.equals(user.getName())) {
            Log.info(()->"UserId in the path {" + userId + "} and in the body {" + user.getName() + "} do not match.");
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        boolean changed = false;
        // Apply updates only for non-null fields (null == no change)
        if (user.getName() != null) {
            stored.setName(user.getName());
            changed = true;
        }
        if (user.getPwd() != null) {
            stored.setPwd(user.getPwd());
            changed = true;
        }
        if (user.getDisplayName() != null) {
            stored.setDisplayName(user.getDisplayName());
            changed = true;
        }
        if (user.getDomain() != null) {
            stored.setDomain(user.getDomain());
            changed = true;
        }

        if (changed) {
            try {
                hibernate.update(stored);
            } catch (Exception x) {
                x.printStackTrace();
                return Result.error(ErrorCode.INTERNAL_ERROR);
            }
        }

        return Result.ok(stored);
    }

    @Override
    public Result<User> deleteUser(String userId, String password) {
        Log.info(String.format("deleteUser : name = %s", userId));

        Result<User> r = getUser(userId, password);
        if (!r.isOK())
            return Result.error(r);

        User stored = r.value();

        try {
            hibernate.delete(stored);
        } catch (Exception x) {
            x.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }

        return Result.ok(stored);
    }

    @Override
    public Result<List<User>> searchUsers(String userId, String password, String pattern) {
        Log.info(String.format("searchUsers : pattern = %s", pattern));

        if (pattern == null) {
            Log.info("Invalid parameters.");
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        Result<User> r = getUser(userId, password);
        if (!r.isOK())
            return Result.error(r);

        String safePattern = pattern.toLowerCase().replace("'", "''");
        String jpql = "from User u where lower(u.name) like '%" + safePattern + "%'";
        List<User> users;
        try {
            users = hibernate.jpql(jpql, User.class);
        } catch (Exception x) {
            x.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }

        // Do not expose passwords in the response
        users = users.stream()
                .map(u -> new User(u.getName(), "", u.getDomain(), u.getDisplayName()))
                .collect(Collectors.toList());
        return Result.ok(users);
    }

    public Result<Boolean> userExists(String userId) {
        try {
            User u = hibernate.get(User.class, userId);
            return Result.ok(u != null);
        } catch (Exception e) {
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }
}
