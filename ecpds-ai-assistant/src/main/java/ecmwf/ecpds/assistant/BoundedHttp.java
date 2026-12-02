package ecmwf.ecpds.assistant;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

final class BoundedHttp {
    private BoundedHttp() {
    }

    static HttpResponse.BodyHandler<byte[]> bytes(int limit) {
        return ignored -> new HttpResponse.BodySubscriber<>() {
            private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
            private Flow.Subscription subscription;
            private long count;
            private boolean failed;

            public CompletionStage<byte[]> getBody() {
                return delegate.getBody();
            }

            public void onSubscribe(Flow.Subscription value) {
                subscription = value;
                delegate.onSubscribe(value);
            }

            public void onNext(List<ByteBuffer> buffers) {
                if (failed)
                    return;
                for (var buffer : buffers)
                    count += buffer.remaining();
                if (count > limit) {
                    failed = true;
                    subscription.cancel();
                    delegate.onError(new IOException("Upstream response exceeds its limit"));
                } else {
                    delegate.onNext(buffers);
                }
            }

            public void onError(Throwable error) {
                if (!failed) {
                    failed = true;
                    delegate.onError(error);
                }
            }

            public void onComplete() {
                if (!failed)
                    delegate.onComplete();
            }
        };
    }
}
