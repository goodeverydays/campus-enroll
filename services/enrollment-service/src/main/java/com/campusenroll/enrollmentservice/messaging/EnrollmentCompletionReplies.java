package com.campusenroll.enrollmentservice.messaging;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
public class EnrollmentCompletionReplies {
    private final String replyQueue;
    private final Semaphore slots = new Semaphore(8);
    private final ConcurrentHashMap<String, CountDownLatch> pending = new ConcurrentHashMap<>();

    public EnrollmentCompletionReplies(@Qualifier("enrollmentCompletionQueue") Queue queue) {
        replyQueue = queue.getName();
    }

    public CountDownLatch register(String requestId) {
        if (!slots.tryAcquire()) {
            return null;
        }
        CountDownLatch latch = new CountDownLatch(1);
        if (pending.putIfAbsent(requestId, latch) != null) {
            slots.release();
            return null;
        }
        return latch;
    }

    public String replyTo(String requestId) {
        return pending.containsKey(requestId) ? replyQueue : null;
    }

    @RabbitListener(queues = "#{enrollmentCompletionQueue.name}", ackMode = "AUTO")
    public void receive(Message message) {
        if (message.getBody().length == 36) {
            CountDownLatch latch = pending.get(new String(message.getBody(), StandardCharsets.US_ASCII));
            if (latch != null) {
                latch.countDown();
            }
        }
    }

    public boolean observed(CountDownLatch latch) {
        try {
            return latch != null && latch.await(450, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public void unregister(String requestId, CountDownLatch latch) {
        if (latch != null && pending.remove(requestId, latch)) {
            slots.release();
        }
    }
}
