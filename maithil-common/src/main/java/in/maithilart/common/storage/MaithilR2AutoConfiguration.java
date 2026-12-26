package in.maithilart.common.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
public class MaithilR2AutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public R2StorageService r2StorageService(
            @Value("${maithil.r2.enabled:false}") boolean enabled,
            @Value("${maithil.r2.account-id:}") String accountId,
            @Value("${maithil.r2.access-key-id:}") String accessKeyId,
            @Value("${maithil.r2.secret-access-key:}") String secretAccessKey,
            @Value("${maithil.r2.bucket:maithilart-backups}") String bucket) {
        return new R2StorageService(enabled, accountId, accessKeyId, secretAccessKey, bucket);
    }
}
