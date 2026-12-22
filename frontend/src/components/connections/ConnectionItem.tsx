import { useNavigate } from "react-router-dom";
import { useGetUserInfoFromId } from "@/api/query/UserQueries";
import '@/styles/components-styles/connections/ConnectionItem.css';
import { useAuth } from "@context/AuthContext";
import { useState } from "react";
import { profilePhotoUrlConstant } from "@/constants/PhotoUrls";
import { toast } from "react-toastify";
import { useQueryClient } from "@tanstack/react-query";
import { UnfollowUser } from "@methods/FollowingMethods";

type ConnectionItemProp = { 
    id: number; 
    index: number;
    isFollowing: boolean;
}

export default function ConnectionItem({id, index, isFollowing}: ConnectionItemProp) {
    const { session } = useAuth();
    const authUser = session.user;

    const {data: user} = useGetUserInfoFromId(id);
    const navigate = useNavigate();
    const [isHovered, setIsHovered] = useState(false);
    const queryClient = useQueryClient();

    const handleUnfollow = async (event: React.MouseEvent<HTMLButtonElement>) => {
        event.stopPropagation();
        if (!authUser || !user?.data) return;

        try {
            await UnfollowUser(user.data.userId, authUser.userId);
            toast(`Unfollowed ${user.data.username}`);
            await queryClient.invalidateQueries({ queryKey: ["connections"] });
        } catch (error) {
            console.error("Failed to unfollow user:", error);
            toast.error("Could not unfollow user.");
        }
    };
    
    return (
        <div key={index} className="connectionEntityItem" onClick={()=> {
            navigate(`/${user?.data.username}`)
        }}>
            <div className="profilePhotoConnectionPageContainer">
                <img src={user?.data.profilePhoto == null ? profilePhotoUrlConstant : user?.data.profilePhoto} className="profilePhotoConnectionPage"/>
            </div>
            <div className="userInfoContainer">
                <span className="userNameConnectionItemText">{user?.data.name}</span>
                <span className="usernameConnectionItemText">@{user?.data.username}</span>
                {
                    user?.data.bio && (
                        <span>{user?.data.bio}</span>
                    )
                }
            </div>
            <div className="followButtonContainer" onMouseEnter={()=> {setIsHovered(true)}} onMouseLeave={()=> {setIsHovered(false)}}>
                {
                    authUser?.userId !== user?.data.userId && (
                        isFollowing ? (
                            isHovered ? (
                                <button className="unfollowButton" onClick={handleUnfollow}>Unfollow</button>
                            ) : (
                                <button className="followButton">Following</button>
                            )
                        ) : (
                            <button className="followButton">Follow</button>
                        )
                    )
                }
            </div>
        </div>
    )
}