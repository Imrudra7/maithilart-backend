package in.maithilart.user.watcher;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import in.maithilart.common.event.wakeup.MaithilDeliveryWakeupEvent;
import org.springframework.stereotype.Service;

import in.maithilart.common.concurrency.MaithilAsyncUtils;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.common.event.util.Messenger;
import in.maithilart.user.entity.UserProfile;
import in.maithilart.user.repository.UserProfileRepository;

@Service
public class UserWatcher {

	private final UserProfileRepository profileRepository;
	private final MaithilEventPoller eventPoller;
	private final MicroserviceNameProvider microserviceNameProvider;
	private final Messenger messenger;
	private final Executor dbWorkerExecutor;

	public UserWatcher(UserProfileRepository profileRepository, MaithilEventPoller eventPoller, Messenger messenger,
			MicroserviceNameProvider microserviceNameProvider) {
		this(profileRepository, eventPoller, messenger, microserviceNameProvider, Runnable::run);
	}

	@Autowired
	public UserWatcher(UserProfileRepository profileRepository, MaithilEventPoller eventPoller, Messenger messenger,
			MicroserviceNameProvider microserviceNameProvider,
			@Qualifier("maithilDbReadExecutor") Executor dbWorkerExecutor) {
		super();
		this.profileRepository = profileRepository;
		this.eventPoller = eventPoller;
		this.microserviceNameProvider = microserviceNameProvider;
		this.messenger = messenger;
		this.dbWorkerExecutor = dbWorkerExecutor != null ? dbWorkerExecutor : Runnable::run;
	}

	@EventListener
	public void onWakeup(MaithilDeliveryWakeupEvent ignored) {
		poll();
	}

	@Scheduled(fixedDelay = 30000)
	public synchronized void poll() {
		List<DeliveryRecord> deliveries = eventPoller
				.pollPendingDeliveries(microserviceNameProvider.getMicroservicename(), 50);
		if (deliveries == null || deliveries.isEmpty()) {
			return;
		}
		MaithilAsyncUtils.runKeyStriped(deliveries, this::deliveryStripeKey, delivery -> {
			try {
				process(delivery);
				eventPoller.markSuccess(delivery.getDeliveryId());
			} catch (Exception ex) {
				eventPoller.markFailed(delivery, ex.getMessage(), ex);
			}
		}, dbWorkerExecutor, 8000L);
	}

	private String deliveryStripeKey(DeliveryRecord delivery) {
		if (delivery.getEntityId() != null) {
			return delivery.getEntityId().toString();
		}
		return delivery.getDeliveryId() != null ? delivery.getDeliveryId().toString() : "default";
	}

	private void process(DeliveryRecord delivery) {

		switch (delivery.getEventType()) {

		case MaithilConstants.USER_CREATED -> handleUserCreated(delivery);

		// case MaithilConstants.ORDER_CANCELLED -> handleOrderCancelled(delivery);

		// case MaithilConstants.ORDER_CREATED -> handleOrderCreated(delivery);

		default -> throw new IllegalArgumentException("Unsupported Event : " + delivery.getEventType());
		}
	}

	private void handleUserCreated(DeliveryRecord delivery) {
		initializeUserProfile(delivery.getPayload());
	}

	private void initializeUserProfile(String payload) {

		Map<String, Object> data = messenger.unpack(payload);
		UUID uid = UUID.fromString((String) data.get("userId"));
		if (profileRepository.existsById(uid)) {
			return;
		}

		UserProfile profile = new UserProfile();
		profile.setId(uid);
		profile.setFullName((String) data.get("fullName"));
		profile.setEmail((String) data.get("email"));
		profile.setCreatedAt(Instant.now());

		try {
			profileRepository.save(profile);
		} catch (org.springframework.dao.DataIntegrityViolationException ignored) {
			// Already created synchronously by on-demand getProfile/updateProfile
		}

		System.out.println("User Profile Initialized with id: " + profile.getId());
	}
}