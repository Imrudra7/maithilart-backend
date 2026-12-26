package in.maithilart.common.event.publisherimpl;

import java.sql.Timestamp;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.db.DatabaseExecutor;
import in.maithilart.common.dto.MaithilEventMessage;
import in.maithilart.common.event.publisher.MaithilEventPublisher;
import in.maithilart.common.event.util.Messenger;
import in.maithilart.common.event.wakeup.MaithilEventWakeupPublisher;

public class DatabaseCommunicatorPublisher implements MaithilEventPublisher {
	private static final Logger log = LoggerFactory.getLogger(DatabaseCommunicatorPublisher.class);

	private final DatabaseExecutor databaseExecutor;
	private final Messenger messenger;
	@Autowired(required = false)
	private MaithilEventWakeupPublisher wakeupPublisher;

	public DatabaseCommunicatorPublisher(DatabaseExecutor databaseExecutor, Messenger messenger) {

		this.databaseExecutor = databaseExecutor;
		this.messenger = messenger;
	}

	@Override
	public void publish(MaithilEventMessage event) throws Exception {
		log.info("Publishing Event : "+event);
		
		String idempotencyKey = event.getEventType() + "-" + event.getEntityId();
		Object correlationIdRaw = event.getMetadata().get("correlationId");
		UUID correlationId = correlationIdRaw != null ? UUID.fromString(correlationIdRaw.toString()) : null;
		String idempotencyValue = (String) event.getMetadata().get("IDEMPOTENCY-VALUE");
		
		if(null != idempotencyValue && !idempotencyValue.isEmpty()) {
			idempotencyKey += ("-"+idempotencyValue);
		}
		
		log.info("EVENT PAYLOAD  : " + event.getPayload());
		log.info("EVENT METADATA : " + event.getMetadata());
		try {
		databaseExecutor.update(MaithilConstants.EVENT_PUBLISH_QUERY, UUID.fromString(event.getEventId()), // event_id
				event.getEventType(), // event_type
				event.getEntityType(), // entity_type
				event.getEntityId(), // entity_id
				messenger.pack(event.getPayload()), // payload
				messenger.pack(event.getMetadata()),
				MaithilConstants.PAYLOAD_VERSION, // payload_version
				idempotencyKey, // idempotency_key
				event.getPublisher(), // publisher
				correlationId, // correlation_id
				event.getStatus(), // status
				Timestamp.from(event.getOccurredAt())); // created_at
		if (wakeupPublisher != null) {
			wakeupPublisher.notifyEventPublished(event.getEventType());
		}
		} catch (Exception e) {
		    log.error("❌ FAILED TO PUBLISH EVENT", e);
		    throw e;
		}
	}

}
