package com.campusenroll.enrollmentworker.messaging;

import com.campusenroll.enrollmentworker.service.EnrollmentWorkerService;
import java.io.IOException;

import com.rabbitmq.client.Channel;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class EnrollmentTaskListener {

    private static final java.util.regex.Pattern REPLY_QUEUE = java.util.regex.Pattern.compile(
            "campus\\.enrollment\\.reply\\.[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final EnrollmentWorkerService workerService;
    private final ObjectMapper objectMapper;
    private final ReliableRabbitPublisher rabbitPublisher;
    private final EnrollmentMessagingProperties properties;
    private final EnrollmentWorkerMetrics metrics;

    public EnrollmentTaskListener(
            EnrollmentWorkerService workerService,
            ObjectMapper objectMapper,
            ReliableRabbitPublisher rabbitPublisher,
            EnrollmentMessagingProperties properties,
            EnrollmentWorkerMetrics metrics) {
        this.workerService = workerService;
        this.objectMapper = objectMapper;
        this.rabbitPublisher = rabbitPublisher;
        this.properties = properties;
        this.metrics = metrics;
    }

    @RabbitListener(queues = "${campus.messaging.queue}")
    public void consume(Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        EnrollmentTask task;
        try {
            task = objectMapper.readValue(message.getBody(), EnrollmentTask.class);
        } catch (IOException exception) {
            routeOrRequeue(
                    message,
                    properties.deadLetterExchange(),
                    properties.deadLetterRoutingKey(),
                    attempt(message),
                    "INVALID_JSON",
                    "invalid_json",
                    deliveryTag,
                    channel);
            return;
        }

        try {
            workerService.process(task);
        } catch (RuntimeException exception) {
            int currentAttempt = attempt(message);
            if (currentAttempt < properties.maxAttempts()) {
                routeOrRequeue(
                        message,
                        properties.retryExchange(),
                        properties.retryRoutingKey(),
                        currentAttempt + 1,
                        exception.getClass().getSimpleName(),
                        "retry",
                        deliveryTag,
                        channel);
                return;
            }
            try {
                rabbitPublisher.send(
                        properties.deadLetterExchange(),
                        properties.deadLetterRoutingKey(),
                        routedMessage(
                                message,
                                currentAttempt,
                                exception.getClass().getSimpleName()));
                workerService.failAfterRetries(
                        task,
                        "Enrollment worker retry attempts exhausted",
                        currentAttempt,
                        exception.getClass().getSimpleName());
            } catch (RuntimeException finalizationFailure) {
                channel.basicNack(deliveryTag, false, true);
                metrics.record("requeue");
                return;
            }
            channel.basicAck(deliveryTag, false);
            metrics.record("dead_letter");
            return;
        }
        // Processing committed. A lost ACK belongs to broker redelivery, not business retries.
        channel.basicAck(deliveryTag, false);
        metrics.record("processed");
        notifyCompletion(message, channel, task.requestId());
    }

    private void notifyCompletion(Message original, Channel channel, String requestId) {
        String queue = original.getMessageProperties().getReplyTo();
        if (queue == null || !REPLY_QUEUE.matcher(queue).matches()) {
            return;
        }
        try {
            // Publication is optional and occurs after the DB commit and task ACK.
            channel.basicPublish("", queue, false, null,
                    requestId.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } catch (IOException | RuntimeException unavailable) {
            metrics.record("completion_hint_failed");
        }
    }

    private void routeOrRequeue(
            Message original,
            String exchange,
            String routingKey,
            int nextAttempt,
            String failureType,
            String successOutcome,
            long deliveryTag,
            Channel channel) throws IOException {
        try {
            rabbitPublisher.send(
                    exchange,
                    routingKey,
                    routedMessage(original, nextAttempt, failureType));
        } catch (RuntimeException publishFailure) {
            channel.basicNack(deliveryTag, false, true);
            metrics.record("requeue");
            return;
        }
        channel.basicAck(deliveryTag, false);
        metrics.record(successOutcome);
    }

    private static Message routedMessage(Message original, int attempt, String failureType) {
        return MessageBuilder.fromClonedMessage(original)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setHeader("x-enrollment-attempt", attempt)
                .setHeader("x-enrollment-failure", failureType)
                .build();
    }

    private static int attempt(Message message) {
        Object value = message.getMessageProperties().getHeader("x-enrollment-attempt");
        if (value instanceof Number number) {
            return Math.max(1, number.intValue());
        }
        return 1;
    }
}
