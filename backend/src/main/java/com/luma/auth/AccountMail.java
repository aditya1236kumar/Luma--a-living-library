package com.luma.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class AccountMail {
    private static final Logger LOG = LoggerFactory.getLogger(AccountMail.class);
    private final JavaMailSender sender;
    private final AuthOptions options;
    private final ThreadPoolTaskExecutor mailExecutor;

    AccountMail(JavaMailSender sender, AuthOptions options,
                @org.springframework.beans.factory.annotation.Qualifier("mailExecutor") ThreadPoolTaskExecutor mailExecutor) {
        this.sender = sender;
        this.options = options;
        this.mailExecutor = mailExecutor;
    }

    @Bean
    static ThreadPoolTaskExecutor mailExecutor() {
        var pool = new ThreadPoolTaskExecutor();
        pool.setThreadNamePrefix("luma-mail-");
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(4);
        pool.setQueueCapacity(100);
        pool.setWaitForTasksToCompleteOnShutdown(true);
        return pool;
    }

    record Link(String email, String token, Purpose purpose) {
        @Override public String toString() { return "Account link [redacted]"; }
    }

    enum Purpose {
        REGISTER("Verify your email", "/verify"),
        RESET("Reset your password", "/reset-password"),
        DELETE("Confirm account deletion", "/delete-account");

        final String subject;
        final String path;
        Purpose(String subject, String path) {
            this.subject = subject;
            this.path = path;
        }
    }

    @TransactionalEventListener
    public void enqueue(Link link) {
        try {
            mailExecutor.execute(() -> deliver(link));
        } catch (RuntimeException failure) {
            LOG.error("Account mail queue unavailable");
        }
    }

    private void deliver(Link link) {
        var mail = new SimpleMailMessage();
        mail.setTo(link.email());
        mail.setFrom(options.sender);
        mail.setSubject("Luma | " + link.purpose().subject);
        mail.setText(link.purpose().subject + " within 15 minutes. Open this link in your browser:\n\n"
                + options.origin + link.purpose().path + "#token=" + link.token()
                + "\n\nIf you did not request this, ignore this email.");
        try {
            sender.send(mail);
        } catch (RuntimeException failure) {
            LOG.error("Account mail delivery failed for {}", link.purpose());
        }
    }
}
