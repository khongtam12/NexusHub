package iuh.fit.channelservice.util;

import feign.FeignException;
import feign.RetryableException;
import iuh.fit.channelservice.exception.ChannelApiException;
import iuh.fit.channelservice.exception.FacebookApiException;
import iuh.fit.channelservice.exception.InstagramApiException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;

public final class FailureClassifier {

    private FailureClassifier() {
    }

    public static boolean isPermanentFailure(Throwable ex) {
        for (Throwable current = ex; current != null; current = nextCause(current)) {
            if (current instanceof FacebookApiException facebookApi) {
                Integer code = facebookApi.getErrorCode();
                return code != null && (code == 10 || code == 100 || code == 190 || code == 200);
            }
            if (current instanceof InstagramApiException instagramApi) {
                if (instagramApi.isOutsideMessagingWindow() || instagramApi.isTokenExpiredOrInvalid()) {
                    return true;
                }
                Integer code = instagramApi.getErrorCode();
                return code != null && (code == 10 || code == 100 || code == 190 || code == 200);
            }
            if (current instanceof ChannelApiException channelApi) {
                Integer code = channelApi.getErrorCode();
                return code != null && (code == 400 || code == 401 || code == 403 || code == 404);
            }
            if (current instanceof FeignException feign) {
                int status = feign.status();
                return status >= 400 && status < 500 && status != 408 && status != 429;
            }
        }
        return false;
    }

    public static boolean isTransientFailure(Throwable ex) {
        for (Throwable current = ex; current != null; current = nextCause(current)) {
            if (current instanceof TransientDataAccessException
                    || current instanceof RecoverableDataAccessException
                    || current instanceof DataAccessResourceFailureException
                    || current instanceof CannotCreateTransactionException) {
                return true;
            }
            if (current instanceof RetryableException
                    || current instanceof SocketTimeoutException
                    || current instanceof ConnectException) {
                return true;
            }
            if (current instanceof FeignException feign) {
                int status = feign.status();
                return status <= 0 || status >= 500 || status == 408 || status == 429;
            }
            if (current instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    private static Throwable nextCause(Throwable current) {
        Throwable cause = current.getCause();
        return cause == current ? null : cause;
    }
}
