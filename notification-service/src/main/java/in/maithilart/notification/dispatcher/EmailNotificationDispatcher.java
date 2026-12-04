package in.maithilart.notification.dispatcher;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.NotificationDeliveryRecord;
import in.maithilart.notification.dto.EmailMessage;
import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.channel.EmailNotification;
import in.maithilart.notification.provider.email.EmailProvider;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.channel.EmailNotificationRepository;


@Service
public class EmailNotificationDispatcher {

	private final EmailNotificationRepository emailNotificationRepository;
	private final NotificationRecipientRepository recipientRepository;
	private final EmailProvider emailProvider;

	public EmailNotificationDispatcher(EmailNotificationRepository emailNotificationRepository,
			NotificationRecipientRepository recipientRepository, EmailProvider emailProvider) {

		this.emailNotificationRepository = emailNotificationRepository;
		this.recipientRepository = recipientRepository;
		this.emailProvider = emailProvider;
	}

	public EmailProviderResult dispatch(Notification notification) throws Exception {

		UUID notificationId = notification.getNotificationId();

		EmailNotification emailNotification = emailNotificationRepository.findById(notificationId)
				.orElseThrow(() -> new IllegalArgumentException("Email notification not found: " + notificationId));

		List<NotificationRecipient> recipients = recipientRepository.findByNotificationId(notificationId);

		if (recipients.isEmpty()) {
			throw new IllegalArgumentException("No recipients found for notification: " + notificationId);
		}

		EmailMessage email = new EmailMessage();

		email.setSubject(emailNotification.getSubject());
		email.setHtmlBody(emailNotification.getHtmlBody());
		email.setTextBody(emailNotification.getTextBody());

		email.setTo(recipients.stream().filter(recipient -> MaithilConstants.TO.equals(recipient.getRecipientType()))
				.map(NotificationRecipient::getRecipient).toList());

		email.setCc(recipients.stream().filter(recipient -> MaithilConstants.CC.equals(recipient.getRecipientType()))
				.map(NotificationRecipient::getRecipient).toList());

		email.setBcc(recipients.stream().filter(recipient -> MaithilConstants.BCC.equals(recipient.getRecipientType()))
				.map(NotificationRecipient::getRecipient).toList());

		if (email.getTo().isEmpty() && email.getCc().isEmpty() && email.getBcc().isEmpty()) {

			throw new IllegalArgumentException("No valid email recipients found for notification: " + notificationId);
		}

		return emailProvider.send(email);
	}
}