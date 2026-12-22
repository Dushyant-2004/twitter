import { ArrowLeft } from "lucide-react";
import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import "@styles/pages-styles/SettingsPage.css";
import { useAuth } from "@/context/AuthContext";
import { deleteUserAccount } from "@/api/service/UserService";
import { toast } from "react-toastify";

export default function DeleteAccount() {
    useEffect(() => { document.title = "Settings" }, []);
    const navigate = useNavigate();
    const { session, setSession } = useAuth();
    const authUser = session.user;

    const [passwordForDeleting, setPasswordForDeleting] = useState<string>("");
    const [isDeleting, setIsDeleting] = useState<boolean>(false);

    async function deleteAccount() {
        if (!authUser || !passwordForDeleting || isDeleting) {
            return;
        }
        try {
            setIsDeleting(true);
            const deletingAccountResult = await deleteUserAccount(passwordForDeleting);
            if (deletingAccountResult.data === "success") {
                setSession({ user: null, isLoggedIn: false });
                navigate("/auth");
                toast("Your account has been deleted successfully.");
            } else if (deletingAccountResult.data === "failure: incorrect password") {
                toast("Incorrect password. Account not deleted.");
            } else {
                toast("Failed to delete your account.");
            }
        } catch (error) {
            console.error(error);
            toast("An error occurred while deleting your account.");
        } finally {
            setIsDeleting(false);
        }
    }

    return (
        <div className="settingsPageContainer">
            <div className="notificationHeadingContainer">
                <div className="arrowLeftNotificationViewerHeaderContainer">
                    <ArrowLeft
                        className="arrowLeftNotificationViewerHeader"
                        size={20}
                        onClick={() => {
                            if (window.history.length > 1) {
                                navigate(-1);
                            } else {
                                navigate('/home');
                            }
                        }}
                    />
                </div>
                <span className="notificationHeaderHeadingSpan">Settings</span>
            </div>

            <div className="settingsFormContainer">
                <span className="settingsFormHeading" style={{ color: 'red' }}>Delete account</span>
                <span style={{ fontWeight: 'bold', fontStyle: 'italic', color: "grey" }}>Note: This account is irreversible.</span>
                <form className="formItself" onSubmit={(e) => {
                    e.preventDefault();
                    deleteAccount();
                }}>
                    <div className="formRow">
                        <input
                            type="password"
                            value={passwordForDeleting}
                            placeholder="Password"
                            onChange={(e) => setPasswordForDeleting(e.target.value)}
                            className="formInputField"
                        />
                        <button
                            className="formSubmitButton"
                            disabled={!passwordForDeleting || isDeleting}
                            type="submit"
                        >{isDeleting ? "Deleting..." : "Delete"}</button>
                    </div>
                </form>
            </div>



        </div>
    )
}