package com.larpsmp.moneyevent.email;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.UUID;

/**
 * Development mail sink: writes each message as a text file instead of sending it.
 *
 * <p>Enabled only with {@code LARPSMP_EMAIL_MODE=sink}. It exercises the real challenge issue and
 * verify path (hashing, expiry, attempts, cooldown) without a mail provider. Reading a code needs
 * access to the server's filesystem, which already implies console access, so it is not a bypass.
 * Never enable it on a server that real players use.
 */
public final class FileSinkEmailSender implements EmailSender {

    private final Path directory;

    public FileSinkEmailSender(Path directory) {
        this.directory = directory;
    }

    public Path directory() {
        return directory;
    }

    @Override
    public void send(EmailMessage message) throws EmailSendException {
        try {
            Files.createDirectories(directory);
            String name = Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 8) + ".txt";
            String body = "To: " + message.to() + "\n"
                    + "Subject: " + message.subject() + "\n\n"
                    + message.textBody() + "\n";
            Files.writeString(directory.resolve(name), body, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException exception) {
            throw new EmailSendException("Mail sink write failed: " + exception.getMessage(), exception);
        }
    }
}
