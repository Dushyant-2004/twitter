package com.social.twitter.connections.internal.controller;

import com.social.twitter.connections.ConnectionService;
import com.social.twitter.connections.internal.dto.FollowerFolloweeDTO;
import com.social.twitter.connections.internal.entity.ConnectionEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/connection")
public class ConnectionController {

    @Autowired
    private ConnectionService connectionService;

    @PostMapping("/addConnection")
    public ConnectionEntity addConnection(@RequestBody ConnectionEntity connectionEntity){
        return connectionService.addConnection(connectionEntity);
    }

    @PostMapping("/deleteConnectionById")
    public String deleteConnectionById(@RequestParam Long connectionId){
        return connectionService.deleteConnectionById(connectionId);
    }

    @PostMapping("/deleteConnectionByEntity")
    public String deleteConnectionByEntity(@RequestBody ConnectionEntity connectionEntity){
        return connectionService.deleteConnectionByEntity(connectionEntity);
    }

    @GetMapping("/getUserConnections")
    public FollowerFolloweeDTO getUserConnections(@RequestParam Long userId){
        FollowerFolloweeDTO dto = new FollowerFolloweeDTO();

        dto.setFolloweeList(connectionService.getUsersFollowedByUser(userId));
        dto.setFollowerList(connectionService.getFollowersOfAUser(userId));

        return dto;
    }

    @PostMapping("/deleteConnectionByFollowerAndFolloweeId")
    public String deleteConnectionByFollowerAndFolloweeId(@RequestParam Long followerId, @RequestParam Long followeeId){
        return connectionService.deleteConnectionByFollowerAndFolloweeId(followerId, followeeId);
    }

    @GetMapping("/getUserConnectionsList")
    public Set<Long> getUserConnectionsList(@RequestParam Long userId){
        Set<Long> connections = new HashSet<>();
        List<ConnectionEntity> followees = connectionService.getUsersFollowedByUser(userId);
        for (ConnectionEntity connectionEntity : followees){
            connections.add(connectionEntity.getFolloweeId());
        }
        connections.add(userId);
        return connections;
    }


}