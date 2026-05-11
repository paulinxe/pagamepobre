package com.pagamepobre.api.group.service;

import com.pagamepobre.api.group.repository.GroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class GroupPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(GroupPurgeJob.class);

    private final GroupRepository groupRepository;

    public GroupPurgeJob(GroupRepository groupRepository) {
        this.groupRepository = groupRepository;
    }

    @Scheduled(cron = "${app.group.purge-cron:0 0 * * * *}")
    public void purgeExpiredGroups() {
        int deleted = groupRepository.deleteExpired();
        log.info("Group purge complete: {} group(s) deleted", deleted);
    }
}
