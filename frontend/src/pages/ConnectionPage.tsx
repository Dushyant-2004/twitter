import { useParams } from "react-router-dom";
import { useAuth } from "@context/AuthContext";
import { useGetUserConnections, useGetUserInfoFromUsername } from "@/api/query/UserQueries";
import ConnectionItem from "@components/connections/ConnectionItem";

import '@/styles/pages-styles/ConnectionPage.css';
import ConnectionPageHeader from "@components/connections/ConnectionPageHeader";
import ConnectionErrorMessages from "@components/connections/ConnectionErrorMessages";
import type { FollowerFolloweeNumbers } from "@/types/Connections/FollowerFolloweeNumbers";
import { extractIdsFromDTO } from "@/methods/ExtractUsers";

export default function ConnectionPage() {
    const { session } = useAuth();
    const authUser = session.user;

    const { username } = useParams<{ username: string }>();
    const { connectionType } = useParams<{ connectionType: string }>();

    const { data: userInfo } = useGetUserInfoFromUsername(username!);
    const userId = userInfo?.data?.userId ?? -1;
    
    const {data: userConnectionQueryData}= useGetUserConnections(userId);
    const {data: authUserConnectionQueryData} = useGetUserConnections(authUser?.userId ?? 0);
    const followers = userConnectionQueryData?.data.followerList;
    const followees = userConnectionQueryData?.data.followeeList;

    const authUserDto = authUserConnectionQueryData?.data;
    const authUserConnectionIds: FollowerFolloweeNumbers | null = authUserDto ? extractIdsFromDTO(authUserDto) : null;

    const isAuthUserFollowing = (id: number) => authUserConnectionIds?.followee.includes(id) ?? false;
    //const isFollowing = idNumbers?.follower.includes(authUser?.id ?? -1);
        
    if (connectionType === "followers"){
        if (followers?.length === 0){
            if (authUser?.username === username){
                return ( 
                <ConnectionErrorMessages heading="No followers" message="You don't have any followers" userInfo={userInfo?.data}/>);
            }
            else {
                return (<ConnectionErrorMessages userInfo={userInfo?.data} heading="No followees" message="This person is not following anyone" />)
            }
        }
        else {
            return (
                <div className="connectionContentContainer">
                    <ConnectionPageHeader 
                        previousPageUrl={`/${username}`} 
                        username={username!} 
                        name={userInfo?.data.name} 
                    />
                    {
                        followers?.map((follower, index: number) => {
                            return (
                                <ConnectionItem
                                    id={follower.followerId}
                                    key={index}
                                    index={index}
                                    isFollowing={isAuthUserFollowing(follower.followerId)}
                                />
                            );
                        })
                    }
                </div>
            )
        }
    }
    
    if (connectionType === "following"){
        if (followees?.length === 0){
            if (authUser?.username === username){
                return (<ConnectionErrorMessages userInfo={userInfo?.data} heading="No followees" message="You aren't following anyone. Search users to follow someone"/>);
            }
            else {
                return (<ConnectionErrorMessages userInfo={userInfo?.data} heading="No followees" message="This person is not following anyone" />)
            }
        }
        else {
            return (
                <div className="connectionContentContainer">
                    <ConnectionPageHeader 
                        previousPageUrl={`/${username}`} 
                        username={username!} 
                        name={userInfo?.data.name} 
                    />
                    {
                        followees?.map((followee, index: number) => (
                            <ConnectionItem id={followee.followeeId} 
                            index={index} key={index} isFollowing={isAuthUserFollowing(followee.followeeId)} />
                        ))
                    }
                </div>
            )
        }
    }

    else {
        return (<ConnectionErrorMessages heading="This page doesn't exist." message="Try some other URL."/>)
    }
}