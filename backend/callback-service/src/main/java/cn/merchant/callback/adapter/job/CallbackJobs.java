package cn.merchant.callback.adapter.job;

import cn.merchant.callback.application.EventInbox;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
public class CallbackJobs {
    private final EventInbox inbox;

    public CallbackJobs(EventInbox inbox) { this.inbox = inbox; }

    @Scheduled(fixedDelay = 1500, initialDelay = 1500)
    public void recover() { inbox.recover(); }

    @Scheduled(fixedDelayString = "${merchant.callback.reconcile-ms:300000}", initialDelay = 60000)
    public void reconcile() { inbox.reconcile(); }
}
