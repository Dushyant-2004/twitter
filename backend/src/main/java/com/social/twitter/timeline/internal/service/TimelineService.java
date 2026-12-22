package com.social.twitter.timeline.internal.service;

import com.social.twitter.connections.ConnectionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class TimelineService {

    private final ConnectionService connectionService;

    public List<Long> getFollowees(Long userId){
        return connectionService.getUserFollowees(userId).stream().toList();
    }

}
