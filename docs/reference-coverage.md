# Android reference review · reference branch, including historical notes through build 192

The first table supersedes the historical status notes. Times are approximate chapter samples. V means seen in a sampled frame. I means inferred from the written brief. A visible action does not establish server behavior. Each pending row still needs the indicated scenario and cross-device comparison. Source paths are relative to the Android package. No reference media is included. This is a partial inventory. A result applies only to the named subtest. For implementation boundaries and deployment prerequisites see [reference-progress.md](reference-progress.md).

|ID|Reference|Basis|Role|Entry and control|Expected result|Data|Failure or undo|Source|Test|Status and evidence|
|---|---|---|---|---|---|---|---|---|---|---|
|01.01|R1 00:00|V|Member|Dock → Home|Return to feed|Navigation state|Back restores tab|ui/ShortsApp.kt|T01|Pending · R1 sample / T01 needed|
|01.02|R1 00:00|V|Member|Dock → Reels|Resume active video|Navigation state|Back restores tab|ui/ShortsApp.kt|T01|Pending · R1 sample / T01 needed|
|01.03|R1 00:00|V|Member|Dock → Messages|Open inbox|Navigation state|Back restores tab|ui/ShortsApp.kt|T01|Pending · R1 sample / T01 needed|
|01.04|R1 00:00|V|Member|Dock → Search|Open discovery|Navigation state|Back restores tab|ui/ShortsApp.kt|T01|Pending · R1 sample / T01 needed|
|01.05|R1 00:00|V|Member|Dock → Avatar|Show own account|Navigation state|Back restores tab|ui/ShortsApp.kt|T01|Pending · R1 sample / T01 needed|
|01.06|R1 00:00|I|Member|Dock → Reselect|Keep a single back stack|Navigation state|Back restores tab|ui/ShortsApp.kt|T01|Pending · R1 sample / T01 needed|
|01.07|R1 00:00|I|Member|Dock → Account change|Drop previous session state|Navigation state|Back restores tab|ui/ShortsApp.kt|T01|Pending · R1 sample / T01 needed|
|02.01|R1 00:00–00:26|V|Viewer|Feed → Plus|Create|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.02|R1 00:00–00:26|V|Viewer|Feed → Wordmark|Select feed|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.03|R1 00:00–00:26|V|Viewer|Feed → Heart|Notifications|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.04|R1 00:00–00:26|V|Viewer|Feed → Story ring|Open story|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.05|R1 00:00–00:26|V|Viewer|Feed → Collaborators|List creators|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.06|R1 00:00–00:26|V|Viewer|Feed → Follow|Change relationship|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.07|R1 00:00–00:26|V|Viewer|Feed → Audio|Song details|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.08|R1 00:00–00:26|V|Viewer|Feed → More|Post actions|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.09|R1 00:00–00:26|V|Viewer|Feed → Swipe|Next carousel item|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.10|R1 00:00–00:26|V|Viewer|Feed → Sound|Toggle audio|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.11|R1 00:00–00:26|I|Viewer|Feed → Double tap|Like once|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.12|R1 00:00–00:26|V|Viewer|Feed → Like|Toggle reaction|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.13|R1 00:00–00:26|V|Viewer|Feed → Comment|Thread|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.14|R1 00:00–00:26|V|Viewer|Feed → Repost|Confirm repost|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.15|R1 00:00–00:26|V|Viewer|Feed → Plane|Recipient list|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.16|R1 00:00–00:26|V|Viewer|Feed → Bookmark|Save|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02.17|R1 00:00–00:26|V|Viewer|Feed → Caption|Expand text|posts and users|Retry load|ui/HomeFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|02b.01|R1 06:10|V|Viewer|Feedback → Interested|Record preference|feed_feedback|Dismiss prompt|ui/HomeFeedScreen.kt|T03|Pending · R1 sample / T03 needed|
|02b.02|R1 06:10|V|Viewer|Feedback → Not interested|Suppress suggestion|feed_feedback|Dismiss prompt|ui/HomeFeedScreen.kt|T03|Pending · R1 sample / T03 needed|
|02b.03|R1 06:10|V|Viewer|Feedback → Close|Dismiss|feed_feedback|Dismiss prompt|ui/HomeFeedScreen.kt|T03|Pending · R1 sample / T03 needed|
|02b.04|R1 06:10|I|Viewer|Feedback → Tags|View people|feed_feedback|Dismiss prompt|ui/HomeFeedScreen.kt|T03|Pending · R1 sample / T03 needed|
|03.01|R2 00:03–00:14|I|Sender|Plane → Hold|Reveal recipients|chats and posts|Cancel outside|ui/InstagramQuickActions.kt + ui/ReferenceInteractions.kt|T04|Partial · hit, cancel and public audience checks in ReferenceInteractionsTest. Need two devices|
|03.02|R2 00:03–00:14|I|Sender|Plane → Hover|Enlarge recipient|chats and posts|Cancel outside|ui/InstagramQuickActions.kt + ui/ReferenceInteractions.kt|T04|Partial · hit, cancel and public audience checks in ReferenceInteractionsTest. Need two devices|
|03.03|R2 00:03–00:14|I|Sender|Plane → Release|Send once|chats and posts|Cancel outside|ui/InstagramQuickActions.kt + ui/ReferenceInteractions.kt|T04|Partial · hit, cancel and public audience checks in ReferenceInteractionsTest. Need two devices|
|03.04|R2 00:03–00:14|I|Sender|Plane → Cancel|No message|chats and posts|Cancel outside|ui/InstagramQuickActions.kt + ui/ReferenceInteractions.kt|T04|Partial · hit, cancel and public audience checks in ReferenceInteractionsTest. Need two devices|
|03.05|R2 00:03–00:14|V|Sender|Plane → Sent|Show after acknowledgement|chats and posts|Cancel outside|ui/InstagramQuickActions.kt + ui/ReferenceInteractions.kt|T04|Partial · hit, cancel and public audience checks in ReferenceInteractionsTest. Need two devices|
|03.06|R2 00:03–00:14|I|Sender|Plane → Retry|Reuse operation ID|chats and posts|Cancel outside|ui/InstagramQuickActions.kt + ui/ReferenceInteractions.kt|T04|Partial · hit, cancel and public audience checks in ReferenceInteractionsTest. Need two devices|
|03b.01|R3 00:31|V|Member|Save → Bookmark|Save to All Posts|Saved posts|Unsave|ui/HomeFeedScreen.kt|T03|Pending · R3 sample / T03 needed|
|03b.02|R3 00:31|V|Member|Save → Saved notice|Confirm write|Saved posts|Unsave|ui/HomeFeedScreen.kt|T03|Pending · R3 sample / T03 needed|
|03b.03|R3 00:31|V|Member|Save → Create collection|Name collection|Saved posts|Unsave|ui/HomeFeedScreen.kt|T03|Pending · R3 sample / T03 needed|
|03b.04|R3 00:31|I|Member|Save → Membership|Check contributors|Saved posts|Unsave|ui/HomeFeedScreen.kt|T03|Pending · R3 sample / T03 needed|
|04.01|R2 00:26|V|Commenter|Sheet → Grabber|Expand|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt|T05|Pending · R2 sample / T05 needed|
|04.02|R2 00:26|V|Commenter|Sheet → Comments|Thread title|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt|T05|Pending · R2 sample / T05 needed|
|04.03|R2 00:26|V|Commenter|Sheet → No comments yet|Empty state|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt|T05|Pending · R2 sample / T05 needed|
|04.04|R2 00:26|V|Commenter|Sheet → Start the conversation|Invite input|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt|T05|Pending · R2 sample / T05 needed|
|04.05|R2 00:26|V|Commenter|Sheet → Avatar|Current account|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt|T05|Pending · R2 sample / T05 needed|
|04.06|R2 00:26|V|Commenter|Sheet → GIF|Pick animation|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt|T05|Pending · R2 sample / T05 needed|
|04.07|R2 00:26|V|Commenter|Sheet → Image|Choose attachment|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt|T05|Pending · R2 sample / T05 needed|
|04.08|R2 00:26|V|Commenter|Sheet → Composer|Enter message|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · emulator comment retry and parent test. Device posting still due|
|04.09|R2 00:26|V|Commenter|Sheet → Send arrow|Post once|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · emulator comment retry and parent test. Device posting still due|
|04.10|R2 00:26|I|Commenter|Sheet → Posting|Wait for acknowledgement|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · emulator comment retry and parent test. Device posting still due|
|04.11|R2 00:26|I|Commenter|Sheet → Failure|Keep text and target|Post comments|Retry with draft|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · emulator comment retry and parent test. Device posting still due|
|04b.01|R7 00:00–00:16|V|Commenter|Thread → Pin|Identify pinned comment|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.02|R7 00:00–00:16|V|Commenter|Thread → Reply|Focus child composer|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · emulator comment retry and parent test. Device posting still due|
|04b.03|R7 00:00–00:16|V|Commenter|Thread → Author|Identify creator|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.04|R7 00:00–00:16|V|Commenter|Thread → Previous replies|Page older items|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.05|R7 00:00–00:16|V|Commenter|Thread → More replies|Expand children|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.06|R7 00:00–00:16|V|Commenter|Thread → Heart|Toggle like|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.07|R7 00:00–00:16|V|Commenter|Thread → Thumb down|Clear positive vote|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.08|R7 00:00–00:16|V|Commenter|Thread → Translation|Show translated text|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.09|R7 00:00–00:16|V|Commenter|Thread → Search|Open topic|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.10|R7 00:00–00:16|I|Commenter|Thread → Edit|Update own text|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.11|R7 00:00–00:16|I|Commenter|Thread → Delete|Remove authorized content|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04b.12|R7 00:00–00:16|I|Commenter|Thread → Report|Send moderation request|Post comments|Collapse replies|ui/ModernCommentBottomSheet.kt|T05|Pending · R7 sample / T05 needed|
|04c.01|R7 00:02|V|Commenter|Quick strip → ❤️|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|04c.02|R7 00:02|V|Commenter|Quick strip → 🙌|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|04c.03|R7 00:02|V|Commenter|Quick strip → 🔥|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|04c.04|R7 00:02|V|Commenter|Quick strip → 👏|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|04c.05|R7 00:02|V|Commenter|Quick strip → 😢|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|04c.06|R7 00:02|V|Commenter|Quick strip → 😍|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|04c.07|R7 00:02|V|Commenter|Quick strip → 😮|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|04c.08|R7 00:02|V|Commenter|Quick strip → 😂|Insert at cursor|Draft selection|Backspace|ui/ModernCommentBottomSheet.kt|T05|Partial · selection and repeats in ReferenceInteractionsTest. Check IME|
|05.01|R1 00:43–01:16|V|Owner or viewer|Story → Activity|View activity|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.02|R1 00:43–01:16|V|Owner or viewer|Story → Highlight|Save to highlights|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.03|R1 00:43–01:16|V|Owner or viewer|Story → Send|Share|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.04|R1 00:43–01:16|V|Owner or viewer|Story → Mention|Find accounts|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.05|R1 00:43–01:16|V|Owner or viewer|Story → More|Options|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.06|R1 00:43–01:16|V|Owner or viewer|Story → Message|Reply privately|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.07|R1 00:43–01:16|V|Owner or viewer|Story → Heart|Toggle like|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.08|R1 00:43–01:16|I|Owner or viewer|Story → Hold|Pause|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.09|R1 00:43–01:16|I|Owner or viewer|Story → Close friends|Restrict audience|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|05.10|R1 00:43–01:16|I|Owner or viewer|Story → Expiry|End visibility|stories|Close viewer|ui/StoryViewer.kt|T06|Pending · R1 sample / T06 needed|
|06.01|R1 01:27|V|Viewer|Reel → Reels|Main stream|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.02|R1 01:27|V|Viewer|Reel → Friends|Friend activity|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.03|R1 01:27|V|Viewer|Reel → Heart|Like|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.04|R1 01:27|V|Viewer|Reel → Comment|Open thread|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.05|R1 01:27|V|Viewer|Reel → Repost|Create reference|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.06|R1 01:27|V|Viewer|Reel → Share|Select recipient|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.07|R1 01:27|V|Viewer|Reel → Save|Bookmark|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.08|R1 01:27|I|Viewer|Reel → Swipe|Move one item|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.09|R1 01:27|I|Viewer|Reel → Pause|Stop playback|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.10|R1 01:27|I|Viewer|Reel → Seek|Move playhead|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06.11|R1 01:27|I|Viewer|Reel → Speed|Change playback rate|Video player|Retry playback|ui/VideoFeedScreen.kt|T02|Pending · R1 sample / T02 needed|
|06b.01|R1 04:58|V|Viewer|Explore → Search|Find content|Discovery|Retry results|ui/FlagshipSearchScreen.kt|T02|Pending · R1 sample / T02 needed|
|06b.02|R1 04:58|V|Viewer|Explore → Grid|Open post|Discovery|Retry results|ui/FlagshipSearchScreen.kt|T02|Pending · R1 sample / T02 needed|
|06b.03|R1 04:58|I|Viewer|Explore → Audio search|Find sound|Discovery|Retry results|ui/FlagshipSearchScreen.kt|T02|Pending · R1 sample / T02 needed|
|07.01|R1 01:17|V|Member|Profile → Back|Return|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.02|R1 01:17|V|Member|Profile → Follow|Follow or request|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.03|R1 01:17|V|Member|Profile → Message|Thread|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.04|R1 01:17|V|Member|Profile → Grid|Published media|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.05|R1 01:17|I|Member|Profile → Reels|Creator videos|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.06|R1 01:17|I|Member|Profile → Tagged|Approved tags|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.07|R1 01:17|I|Member|Profile → Followers|People list|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.08|R1 01:17|I|Member|Profile → Following|Following list|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|07.09|R1 01:17|I|Member|Profile → Bell|Notifications|users and follows|Unfollow|ui/ProfileScreen.kt|T07|Pending · R1 sample / T07 needed|
|08.01|R3 00:00–00:21|V|Member|Notifications → Back|Return|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08.02|R3 00:00–00:21|V|Member|Notifications → Featured|Priority events|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08.03|R3 00:00–00:21|V|Member|Notifications → Device alert|Review session|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08.04|R3 00:00–00:21|V|Member|Notifications → Follow|Start relationship|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08.05|R3 00:00–00:21|V|Member|Notifications → Remove|Hide suggestion|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08.06|R3 00:00–00:21|V|Member|Notifications → Contacts|Ask consent|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08.07|R3 00:00–00:21|V|Member|Notifications → Allow|OS permission|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08.08|R3 00:00–00:21|V|Member|Notifications → Deny|Skip import|User notifications|Dismiss suggestion|ui/FlagshipNotificationCenter.kt|T07|Pending · R3 sample / T07 needed|
|08b.01|R6 00:00|V|Owner|Error → Error|Show confirmed revocation|Auth session|Retry network|ui/security/AccountSecurityScreen.kt|T07|Pending · R6 sample / T07 needed|
|08b.02|R6 00:00|V|Owner|Error → OK|Return to sign in|Auth session|Retry network|ui/security/AccountSecurityScreen.kt|T07|Pending · R6 sample / T07 needed|
|08b.03|R6 00:00|I|Owner|Error → Reconnect|Keep valid session|Auth session|Retry network|ui/security/AccountSecurityScreen.kt|T07|Pending · R6 sample / T07 needed|
|09.01|R1 01:53–02:48|V|Member|Inbox → Account|Switch|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.02|R1 01:53–02:48|V|Member|Inbox → Compose|New conversation|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.03|R1 01:53–02:48|V|Member|Inbox → Search|Find chat|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.04|R1 01:53–02:48|V|Member|Inbox → Your note|Open editor|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.05|R1 01:53–02:48|V|Member|Inbox → Map|Map settings|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.06|R1 01:53–02:48|V|Member|Inbox → Music|Pick track|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.07|R1 01:53–02:48|V|Member|Inbox → Requests|Review requests|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.08|R1 01:53–02:48|V|Member|Inbox → Note shared|Confirm publication|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|09.09|R1 01:53–02:48|I|Member|Inbox → Reaction|Reply with context|notes and chat|Dismiss composer|ui/InboxScreen.kt|T08|Pending · R1 sample / T08 needed|
|10.01|R1 01:56|V|Owner|Map → Onboarding|Explain visibility|Map consent, local position and service state|Stop sharing|ui/World3DMapScreen.kt + ui/PrivateMap.kt|T08|Partial · server expiry and audience test. Provider and device checks due|
|10.02|R1 01:56|V|Owner|Map → Next|Choose audience|Map consent, local position and service state|Stop sharing|ui/World3DMapScreen.kt + ui/PrivateMap.kt|T08|Partial · server expiry and audience test. Provider and device checks due|
|10.03|R1 01:56|I|Owner|Map → No one|Disable sharing|Map consent, local position and service state|Stop sharing|ui/World3DMapScreen.kt + ui/PrivateMap.kt|T08|Partial · default and expiry dialog tested (map-privacy.png), service tests passed. GPS and live consent due|
|10.04|R1 01:56|I|Owner|Map → Location permission|Request on use|Map consent, local position and service state|Stop sharing|ui/World3DMapScreen.kt + ui/PrivateMap.kt|T08|Partial · server expiry and audience test. Provider and device checks due|
|10.05|R1 01:56|I|Owner|Map → Expiry|End visibility|Map consent, local position and service state|Stop sharing|ui/World3DMapScreen.kt + ui/PrivateMap.kt|T08|Partial · server expiry and audience test. Provider and device checks due|
|10.06|R1 01:56|I|Owner|Map → Layers|Switch map tiles|Map consent, local position and service state|Stop sharing|ui/World3DMapScreen.kt + ui/PrivateMap.kt|T08|Partial · server expiry and audience test. Provider and device checks due|
|11.01|R3 00:59–01:04|V|Participant|Long press → Super react|Choose reaction|chats|Dismiss menu|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11.02|R3 00:59–01:04|V|Participant|Long press → Plus|More reactions|chats|Dismiss menu|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11.03|R3 00:59–01:04|V|Participant|Long press → Reply|Quote message|chats|Dismiss menu|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11.04|R3 00:59–01:04|V|Participant|Long press → Copy|Copy text|chats|Dismiss menu|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11.05|R3 00:59–01:04|V|Participant|Long press → Translate|Show translation|chats|Dismiss menu|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11.06|R3 00:59–01:04|V|Participant|Long press → Pin|Pin in thread|chats|Dismiss menu|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11.07|R3 00:59–01:04|V|Participant|Long press → Add sticker|Attach sticker|chats|Dismiss menu|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11.08|R3 00:59–01:04|V|Participant|Long press → Delete for you|Select multiple messages|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Partial · selection state, failure and rules tested. Check two clients after restart|
|11.09|R3 00:59–01:04|V|Participant|Long press → Checkbox|Toggle selected row|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Partial · selection state, failure and rules tested. Check two clients after restart|
|11.10|R3 00:59–01:04|V|Participant|Long press → Close|Cancel selection|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Partial · selection state, failure and rules tested. Check two clients after restart|
|11.11|R3 00:59–01:04|V|Participant|Long press → Count|Reflect selected IDs|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Partial · isolated dialog and emulator rules tests passed (selection.png). Two devices and restart due|
|11.12|R3 00:59–01:04|V|Participant|Long press → Confirm|Hide for current account|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Partial · isolated dialog and emulator rules tests passed (selection.png). Two devices and restart due|
|11.13|R3 00:59–01:04|V|Participant|Long press → Cancel|Keep history|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Partial · isolated dialog and emulator rules tests passed (selection.png). Two devices and restart due|
|11.14|R3 00:59–01:04|V|Participant|Long press → Undo|Restore messages|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Partial · isolated dialog and emulator rules tests passed (selection.png). Two devices and restart due|
|11.15|R3 00:59–01:04|V|Participant|Long press → Unsend|Retract own message|chats|Dismiss menu|ui/FlagshipChatComponents.kt + ui/chat/MessageSelection.kt + model/SocialRepository.kt|T09|Implemented · check retraction, quotes and notification on receiving device|
|11b.01|R1 02:53–03:42|V|Participant|Draw → Try it|Begin drawing|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Pending · R1 sample / T09 needed|
|11b.02|R1 02:53–03:42|I|Participant|Draw → Pen|Draw|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.03|R1 02:53–03:42|I|Participant|Draw → Arrow|Add arrow|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.04|R1 02:53–03:42|I|Participant|Draw → Marker|Highlight|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.05|R1 02:53–03:42|I|Participant|Draw → Glow|Neon path|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.06|R1 02:53–03:42|I|Participant|Draw → Eraser|Remove path|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.07|R1 02:53–03:42|I|Participant|Draw → Undo|Remove last stroke|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.08|R1 02:53–03:42|I|Participant|Draw → Send|Share drawing|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.09|R1 02:53–03:42|I|Participant|Draw → Save as sticker|Save reusable sticker|Drawing|Cancel canvas|ui/chat/ChatDrawAnywhereSheet.kt|T09|Implemented · compare exported strokes and test per-account tray|
|11b.10|R1 02:53–03:42|I|Participant|Draw → Hide all|Hide compatible attachments|Session-only|Reopen thread|ui/FlagshipChatComponents.kt|T09|Partial · session filter for stickers, GIFs and uncaptioned drawings. Check long press and reopen|
|11c.01|R3 01:14–01:35|V|Participant|Composer → Camera|Capture|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Implemented · physical picker and sticker round trip due|
|11c.02|R3 01:14–01:35|V|Participant|Composer → Text|Type|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11c.03|R3 01:14–01:35|V|Participant|Composer → Sticker|Choose sticker|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Implemented · physical picker and sticker round trip due|
|11c.04|R3 01:14–01:35|V|Participant|Composer → GIF|Search|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11c.05|R3 01:14–01:35|V|Participant|Composer → Microphone|Record|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11c.06|R3 01:14–01:35|V|Participant|Composer → Effects|Select style|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11c.07|R3 01:14–01:35|V|Participant|Composer → Send|Post message|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|11c.08|R3 01:14–01:35|I|Participant|Composer → Music|Share audio|chats|Retain unsent draft|ui/FlagshipChatComponents.kt|T09|Pending · R3 sample / T09 needed|
|12.01|R1 03:42–04:37|V|Participant|Camera → Close|Release camera|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt|T09|Implemented · synthetic inputs only. Camera hardware and DM delivery due|
|12.02|R1 03:42–04:37|V|Participant|Camera → Flash|Toggle photo flash when available|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt|T09|Implemented · synthetic inputs only. Camera hardware and DM delivery due|
|12.03|R1 03:42–04:37|V|Participant|Camera → Create|Text mode|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt + ui/chat/CameraEdits.kt|T09|Partial · portrait renderer tested (create-card.png). Camera and delivery due|
|12.04|R1 03:42–04:37|V|Participant|Camera → Boomerang|Loop|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt + ui/chat/CameraEdits.kt|T09|Partial · synthetic loop encoded and decoded (loop-test.mp4). Capture and delivery due|
|12.05|R1 03:42–04:37|V|Participant|Camera → Layout|Grid|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt + ui/chat/CameraEdits.kt|T09|Partial · synthetic tile order tested. Hardware and delivery due|
|12.06|R1 03:42–04:37|V|Participant|Camera → Capture|Photo|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt|T09|Implemented · synthetic inputs only. Camera hardware and DM delivery due|
|12.07|R1 03:42–04:37|V|Participant|Camera → Flip|Switch camera|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt|T09|Implemented · synthetic inputs only. Camera hardware and DM delivery due|
|12.08|R1 03:42–04:37|I|Participant|Camera → QR|Scan with consent|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt + ui/chat/CameraEdits.kt|T09|Partial · local profile QR decoder tested. Hardware scan and confirmation due|
|12.09|R1 03:42–04:37|I|Participant|Camera → Settings|Open details|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt|T10|Pending · R1 sample / T10 needed|
|12.10|R1 03:42–04:37|I|Participant|Camera → Nicknames|Manage access|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt|T10|Pending · R1 sample / T10 needed|
|12.11|R1 03:42–04:37|I|Participant|Camera → Mute|Persist preference|Camera and settings|Deny access|ui/chat/MessageCameraScreen.kt|T10|Pending · R1 sample / T10 needed|
|13.01|R4 00:00–00:13|V|Caller|Call → Decline|Dismiss call|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|13.02|R4 00:00–00:13|V|Caller|Call → Answer|Join|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|13.03|R4 00:00–00:13|V|Caller|Call → Join|Resume call|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|13.04|R4 00:00–00:13|V|Caller|Call → End call|Release devices|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|13.05|R4 00:00–00:13|I|Caller|Call → Mute|Toggle mic|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|13.06|R4 00:00–00:13|I|Caller|Call → Speaker|Route sound|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|13.07|R4 00:00–00:13|I|Caller|Call → Flip|Switch camera|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|13.08|R4 00:00–00:13|I|Caller|Call → Feedback|Save rating|RTC|End and release|ui/CallActivity.kt|T11|External · test SDK session and two devices required|
|14.01|R4 01:05–01:49|V|Listener|Song → Play|Start sound|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.02|R4 01:05–01:49|V|Listener|Song → Pause|Stop sound|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.03|R4 01:05–01:49|V|Listener|Song → Bookmark|Save audio|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.04|R4 01:05–01:49|V|Listener|Song → Send|Share|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.05|R4 01:05–01:49|V|Listener|Song → Use audio|Open creation|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.06|R4 01:05–01:49|V|Listener|Song → Grid|Open Reel|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.07|R4 01:05–01:49|V|Listener|Song → QR|Generate song code|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.08|R4 01:05–01:49|V|Listener|Song → Save QR|Save image|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|14.09|R4 01:05–01:49|V|Listener|Song → Done|Close|Music catalog|Stop preview|ui/components/AudioPickerSheet.kt|T12|Pending · R4 sample / T12 needed|
|15.01|R5 00:00–01:31|V|Creator|Editor → Recents|Pick album|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.02|R5 00:00–01:31|V|Creator|Editor → Select|Choose media|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.03|R5 00:00–01:31|V|Creator|Editor → Next|Edit|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.04|R5 00:00–01:31|V|Creator|Editor → Audio|Choose sound|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.05|R5 00:00–01:31|V|Creator|Editor → Ratio|Crop|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.06|R5 00:00–01:31|V|Creator|Editor → Text|Overlay|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.07|R5 00:00–01:31|V|Creator|Editor → Color|Choose shade|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.08|R5 00:00–01:31|V|Creator|Editor → Font|Choose style|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.09|R5 00:00–01:31|V|Creator|Editor → Overlay|Add layer|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.10|R5 00:00–01:31|V|Creator|Editor → Filter|Set look|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.11|R5 00:00–01:31|V|Creator|Editor → Edit|Adjust|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|15.12|R5 00:00–01:31|V|Creator|Editor → Done|Apply|Local draft|Cancel edits|ui/editor/EditorToolSheetsA.kt|T13|Pending · R5 sample / T13 needed|
|16.01|R8 00:00–00:23|V|Creator|Timeline → Down|Return|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.02|R8 00:00–00:23|V|Creator|Timeline → Next|Continue|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.03|R8 00:00–00:23|V|Creator|Timeline → Play|Preview|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Partial · trim, speed, boundary math in ReferenceInteractionsTest. Check playback|
|16.04|R8 00:00–00:23|V|Creator|Timeline → Undo|Previous edit|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.05|R8 00:00–00:23|V|Creator|Timeline → Redo|Reapply|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.06|R8 00:00–00:23|V|Creator|Timeline → Scrub|Seek|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Partial · trim, speed, boundary math in ReferenceInteractionsTest. Check playback|
|16.07|R8 00:00–00:23|V|Creator|Timeline → Plus|Append clip|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.08|R8 00:00–00:23|V|Creator|Timeline → Add audio|Choose track|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.09|R8 00:00–00:23|V|Creator|Timeline → Add text|Text layer|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.10|R8 00:00–00:23|V|Creator|Timeline → Voice|Record|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.11|R8 00:00–00:23|V|Creator|Timeline → Captions|Subtitle editor|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.12|R8 00:00–00:23|V|Creator|Timeline → Stickers|Overlay|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.13|R8 00:00–00:23|V|Creator|Timeline → Filters|Apply filter|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.14|R8 00:00–00:23|V|Creator|Timeline → Effects|Apply effect|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|16.15|R8 00:00–00:23|I|Creator|Timeline → Export|Render media|Composition|Undo|ui/editor/EditorTimelineBar.kt|T14|Pending · R8 sample / T14 needed|
|17.01|R5 01:31–02:16|V|Creator|New post → Caption|Describe post|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.02|R5 01:31–02:16|V|Creator|New post → Poll|Add poll|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.03|R5 01:31–02:16|V|Creator|New post → Prompt|Ask question|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.04|R5 01:31–02:16|V|Creator|New post → Tag people|Place tag|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.05|R5 01:31–02:16|V|Creator|New post → Invite collaborators|Invite|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.06|R5 01:31–02:16|V|Creator|New post → Location|Set place|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.07|R5 01:31–02:16|V|Creator|New post → AI label|Mark media|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.08|R5 01:31–02:16|V|Creator|New post → Audience|Choose viewers|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.09|R5 01:31–02:16|V|Creator|New post → More options|Set options|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.10|R5 01:31–02:16|V|Creator|New post → Share|Start upload|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.11|R5 01:31–02:16|V|Creator|New post → Not now|Decline external action|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17.12|R5 01:31–02:16|V|Creator|New post → Progress|Monitor job|Upload job|Retry same job|ui/UploadScreen.kt|T15|Pending · R5 sample / T15 needed|
|17a.01|R5 02:05–02:16|I|Creator|Upload → Queue owner|Require matching signed-in UID|Saved upload specification and Firestore|Manual retry with original account|worker/MediaUploadWorker.kt|T15|Partial · queuedUploadCannotBeAdoptedByAnotherAccount passed. Worker restart and server test due|
|17a.02|R5 02:05–02:16|I|Creator|Upload → Restart|Reuse publication identifier|Saved upload specification and Firestore|Manual retry with original account|worker/MediaUploadWorker.kt|T15|Partial · restartKeepsExistingPublicationOrUsesStableUploadId passed. Worker restart and server test due|
|17a.03|R5 02:05–02:16|I|Creator|Upload → Account change|Suppress prior owner preview|Saved upload specification and Firestore|Manual retry with original account|worker/MediaUploadWorker.kt|T15|Implemented · process restart and server test due|
|17a.04|R5 02:05–02:16|I|Creator|Upload → Original account retry|Recheck account before media read|Saved upload specification and Firestore|Manual retry with original account|worker/MediaUploadWorker.kt|T15|Implemented · process restart and server test due|
|17a.05|R5 02:05–02:16|I|Creator|Upload → Story upload|Scope story publish to creator|Saved upload specification and Firestore|Manual retry with original account|worker/MediaUploadWorker.kt|T15|Implemented · process restart and server test due|
|18.01|R5 01:45|V|Eligible user|Plus → Close|Dismiss|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|Pending · R5 sample / T16 needed|
|18.02|R5 01:45|I|Eligible user|Plus → Restore|Verify entitlement|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.03|R5 01:45|I|Eligible user|Plus → Story preview|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.04|R5 01:45|I|Eligible user|Plus → Replay count|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.05|R5 01:45|I|Eligible user|Plus → Message preview|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.06|R5 01:45|I|Eligible user|Plus → View time|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.07|R5 01:45|I|Eligible user|Plus → Story preference|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.08|R5 01:45|I|Eligible user|Plus → Story fonts|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.09|R5 01:45|I|Eligible user|Plus → Super hearts|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.10|R5 01:45|I|Eligible user|Plus → Extended expiry|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.11|R5 01:45|I|Eligible user|Plus → Bio fonts|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.12|R5 01:45|I|Eligible user|Plus → Viewer search|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.13|R5 01:45|I|Eligible user|Plus → Highlight only|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.14|R5 01:45|I|Eligible user|Plus → Six pins|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.15|R5 01:45|I|Eligible user|Plus → Profile only|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.16|R5 01:45|I|Eligible user|Plus → Story audience|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.17|R5 01:45|I|Eligible user|Plus → Message fonts|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.18|R5 01:45|I|Eligible user|Plus → App icon|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|18.19|R5 01:45|I|Eligible user|Plus → Viewer notice|Enforce eligibility|Entitlements|No purchase|ui/SubscriptionActivity.kt|T16|External · verified entitlement and benefit checks outstanding|
|19.01|R1 05:21|V|Owner|Settings → Search|Filter|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.02|R1 05:21|V|Owner|Settings → Accounts Center|Manage account|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.03|R1 05:21|V|Owner|Settings → Saved|Open collection|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.04|R1 05:21|V|Owner|Settings → Archive|Open history|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.05|R1 05:21|V|Owner|Settings → Your activity|View interactions|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.06|R1 05:21|V|Owner|Settings → Notifications|Choose alerts|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.07|R1 05:21|V|Owner|Settings → Time management|Manage limits|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.08|R1 05:21|I|Owner|Settings → Accessibility|Readability|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.09|R1 05:21|I|Owner|Settings → Privacy|Control audience|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.10|R1 05:21|I|Owner|Settings → Family Center|Supervision|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|19.11|R1 05:21|I|Owner|Settings → Help|Support|User preferences|Restore prior state|ui/SettingsScreen.kt|T16|Pending · R1 sample / T16 needed|
|20.01|All|I|Member|Persistence → Account scope|Separate listeners|Firestore|Retry without duplication|model/SocialRepository.kt|T17|Partial · selected comment, DM and map paths. Full security audit pending|
|20.02|All|I|Member|Persistence → Acknowledgement|Reconcile writes|Firestore|Retry without duplication|model/SocialRepository.kt|T17|Partial · selected comment, DM and map paths. Full security audit pending|
|20.03|All|I|Member|Persistence → Media access|Check current audience|Firestore|Retry without duplication|model/SocialRepository.kt|T17|Partial · selected comment, DM and map paths. Full security audit pending|
|10a.01|R1 01:56|I|Owner|Map privacy → Friends|Only preapproved mutuals|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.02|R1 01:56|I|Owner|Map privacy → Close Friends|Intersect mutuals with close list|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.03|R1 01:56|I|Owner|Map privacy → Only these friends|Confirm a subset|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.04|R1 01:56|I|Owner|Map privacy → Share location|One coarse cell for one minute|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.05|R1 01:56|I|Owner|Map privacy → Stop sharing|Remove latest pin and change revision|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.06|R1 01:56|I|Owner|Map privacy → Permission revoked|Attempt stop on resume|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.07|R1 01:56|I|Owner|Map privacy → Block|Reject next read|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.08|R1 01:56|I|Owner|Map privacy → Sharing status|Show server response|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|10a.09|R1 01:56|I|Owner|Map privacy → Learn more|Explain limits|mapPins and mapApprovals|Expiry or retry|ui/PrivateMap.kt + studio-api/friendMap.ts|T08|Partial · emulator policy tested, live safety provider required|
|12a.01|R1 03:42–04:37|I|Participant|Camera → Hold|Record up to 30 seconds|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.02|R1 03:42–04:37|I|Participant|Camera → Release|Finalize video|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.03|R1 03:42–04:37|I|Participant|Camera → Silent video|Show muted capture when mic denied|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.04|R1 03:42–04:37|I|Participant|Camera → Gallery|Pick photo or video|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.05|R1 03:42–04:37|I|Participant|Camera → Retry|Rebind use cases|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.06|R1 03:42–04:37|I|Participant|Camera → Change colour|Cycle gradients|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.07|R1 03:42–04:37|I|Participant|Camera → Retake last tile|Remove last layout capture|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.08|R1 03:42–04:37|I|Participant|Camera → Scan|Validate internal profile|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.09|R1 03:42–04:37|I|Participant|Camera → Cancel|Dismiss QR destination|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12a.10|R1 03:42–04:37|I|Participant|Camera → Open profile|Navigate after confirmation|Local capture|Dismiss before sending|ui/chat/MessageCameraScreen.kt + CameraEdits.kt|T09|Implemented · camera hardware needed|
|12b.01|R1 03:42–04:37|I|Participant|Camera looks → Blur|Apply to saved capture|Local media|Restore original|ui/chat/MessageCameraScreen.kt|T09|Remaining · compare saved pixels against preview|
|12b.02|R1 03:42–04:37|I|Participant|Camera looks → High detail|Avoid resolution claims|Local media|Restore original|ui/chat/MessageCameraScreen.kt|T09|Remaining · compare saved pixels against preview|
|12b.03|R1 03:42–04:37|I|Participant|Camera looks → HDR look|Preview and export|Local media|Restore original|ui/chat/MessageCameraScreen.kt|T09|Remaining · compare saved pixels against preview|
|12b.04|R1 03:42–04:37|I|Participant|Camera looks → Gloss|Preview and export|Local media|Restore original|ui/chat/MessageCameraScreen.kt|T09|Remaining · compare saved pixels against preview|
|12b.05|R1 03:42–04:37|I|Participant|Camera looks → Bookmark|Save preference|Local media|Restore original|ui/chat/MessageCameraScreen.kt|T09|Remaining · compare saved pixels against preview|
|16a.01|R8 00:00–00:23|I|Editor|Timeline → Zoom|Change scale under fixed cursor|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|16a.02|R8 00:00–00:23|I|Editor|Timeline → Clip boundary|Advance to next segment|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|16a.03|R8 00:00–00:23|I|Editor|Timeline → Paused seek|Refresh preview and timed overlays|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|16a.04|R8 00:00–00:23|I|Editor|Timeline → Drag to end|Clamp to project duration|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|16a.05|R8 00:00–00:23|I|Editor|Timeline → Trim|Calculate effective clip length|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|16a.06|R8 00:00–00:23|I|Editor|Timeline → Playback speed|Include speed in duration|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|16a.07|R8 00:00–00:23|I|Editor|Timeline → Music seek|Align soundtrack|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|16a.08|R8 00:00–00:23|I|Editor|Timeline → Voice seek|Align voice track|Draft and player|Restore previous edit|ui/editor/EditorTimelineBar.kt + EditorCanvasOverlay.kt|T14|Partial · boundary math in ReferenceInteractionsTest, A/V replay due|
|04d.01|R6 00:00–00:06|I|Commenter|Light comments → Composer|Keep typed text on error|posts and nested comments|Retry in same session|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · Firestore emulator, device flow pending|
|04d.02|R6 00:00–00:06|I|Commenter|Light comments → Retry|Reuse pending submission ID|posts and nested comments|Retry in same session|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · Firestore emulator, device flow pending|
|04d.03|R6 00:00–00:06|I|Commenter|Light comments → Reply parent|Reject removed or unrelated parent|posts and nested comments|Retry in same session|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · Firestore emulator, device flow pending|
|04d.04|R6 00:00–00:06|I|Commenter|Light comments → Posting|Disable duplicate taps|posts and nested comments|Retry in same session|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · Firestore emulator, device flow pending|
|04d.05|R6 00:00–00:06|I|Commenter|Light comments → Disabled|Reject new writes|posts and nested comments|Retry in same session|ui/ModernCommentBottomSheet.kt + model/SocialRepository.kt|T05|Partial · Firestore emulator, device flow pending|
|11d.01|R3 00:59–01:04|I|Participant|Chat → Concurrent hide|Keep both personal decisions|chats|Retry or undo|model/SocialRepository.kt + firestore.advanced.rules|T09|Emulator subtest passed · device reload due|
|11d.02|R3 00:59–01:04|I|Participant|Chat → Restore|Only caller leaves hidden list|chats|Retry or undo|model/SocialRepository.kt + firestore.advanced.rules|T09|Emulator subtest passed · device reload due|
|11d.03|R3 00:59–01:04|I|Participant|Chat → Block|Stop new delivery|chats|Retry or undo|model/SocialRepository.kt + firestore.advanced.rules|T09|Emulator subtest passed · device reload due|
|11d.04|R3 00:59–01:04|I|Participant|Chat → Participant change|Reject access grant|chats|Retry or undo|model/SocialRepository.kt + firestore.advanced.rules|T09|Emulator subtest passed · device reload due|
|11d.05|R3 00:59–01:04|I|Participant|Chat → History|Query recent conversations in both directions|chats|Retry or undo|model/SocialRepository.kt + firestore.advanced.rules|T09|Emulator subtest passed · device reload due|

## Build 192 historical inventory

# Social India — Reference Redesign Coverage Matrix (`v12.65.0` / Build `192`)

> **Environment honesty notice:** This headless Linux VM has **no attached Android emulator or physical device** (`adb devices` empty) and no `ffmpeg`. Before/after device screenshots and live 2-account runtime verification **could NOT be executed here** — fixes in `v12.65.0` were diagnosed directly from the user's latest screenshot and codebase inspection. Every item below distinguishes clearly between **code-level redesign compiled/tested in CI** vs **pending real-device / 2-account visual & runtime verification** vs **genuinely missing / externally blocked**.
> **Privacy notice:** No reference recordings, personal handles, messages, QR payloads, songs, ads, counters, or external URLs are stored in this repository.

---

## Status Legend
- `ADDED_V12_65` — Implemented/redesigned in `v12.65.0` (Build `192`) — Live Location, Canonical Deep Links, Story Preview Card, Animated Author Badge, Unified Share Icon & 15+ Messenger/Story/Comment Upgrades
- `FIXED_V12_64` — Rebuilt to eliminate real-device screenshots defects in `v12.64.0`
- `FIXED_V12_63` — Diagnosed from user's real-device screenshots & fixed/redesigned in `v12.63.0`
- `REDESIGNED_V12_62` — Implemented/hardened in `v12.62.0` (including `MasterSpecCoreTest` wired directly into CI)
- `REDESIGNED_V12_61` — Implemented/redesigned in source during `v12.61.0` pass; needs real-device visual screenshot check
- `REDESIGNED_V12_60` — Redesigned & reimplemented in source during `v12.60.0` pass; needs real-device visual screenshot check
- `FIXED_V12_59` — Fixed/implemented in `v12.59.0` pass; CI unit tests passed
- `IMPLEMENTED_PRIOR` — Already present in codebase prior to `v12.59.0` (not yet visually verified side-by-side on device)
- `PARTIAL` — Partially implemented; concrete remaining gap noted
- `MISSING` — Not yet implemented in full
- `UNRESOLVED` — External OS/OEM overlay (`STAR PIC` / `WHAT'S THE MOOD`) — intentionally excluded
- `EXTERNAL_BLOCKED` — Requires external credentials, OAuth review, or paid SDK license

---

## Redesign & Feature Verification Table

| Module | Reference | Control / Redesign Change | Source Files | Backend / Persistence | Code Status | Device Visual & 2-Account Status |
|---|---|---|---|---|---|---|
| Canonical Deep Link Router & `story_viewer/{storyId}` | User Report (`v12.65.0`) | Pure-JVM `SocialDeepLinkParser` supporting `/story/{id}`, `socialindia://story/{id}`, `?story=`, `/reel/{id}`, `/video/{id}`, `?v=`, `/post/{id}`, `/u/{handle}`, `/audio/{id}` + dedicated Firestore `story_viewer/{storyId}` route with graceful expired/missing UI (Story links NEVER open Reels!) | `utils/SocialDeepLinkParser.kt`, `MainActivity.kt`, `model/SharePayload.kt`, `ui/ShortsApp.kt`, `MasterSpecCoreTest.kt` | Firestore `stories/{id}` + App Links | `ADDED_V12_65` | Unit-tested in CI; needs real-device link tap check |
| Messenger Rich Story Preview & Profile Cards (No Raw URLs) | User Report (`v12.65.0`) | Stripped raw URL spam in `ModernShareBottomSheet` for DM Story/Reel/Post/Profile shares; added vertical gradient-ring `ChatStoryPreviewCard` (opens `story_viewer/{id}`) and `ChatProfilePreviewCard` | `ui/ModernShareBottomSheet.kt`, `ui/FlagshipChatComponents.kt` | Firestore `stories` & `users` | `ADDED_V12_65` | Needs 2-account share check |
| Messenger Live Location Sharing & Native Mini-Map Card | User Screenshot (`v12.65.0`) | Added runtime GPS permission flow (`FusedLocationProviderClient` + `LocationManager` fallback) with `Current Location` & `Share Live (1 hour)` options, native Coil `WebMercatorProjection` mini-map preview card, live countdown badge, `Open on Map`, and sender `Stop` control | `ui/FlagshipChatComponents.kt`, `utils/SocialDeepLinkParser.kt`, `utils/WebMercatorProjection.kt` | Firestore `messages` (`mediaType="location"`) | `ADDED_V12_65` | Needs real-device GPS check |
| Compact 2×4 `Share Content` Sheet + DM Polls + Chat Polish | User Screenshot (`v12.65.0`) | Eliminated huge blank sheet gap & `"Keep in\nChat"` wrap (`skipPartiallyExpanded = true` + single-line `LazyRow` pills + 2×4 iOS grid: `Photo / Video / Camera / Stickers / Gift Box / Location / Draw / Poll`); added interactive Firestore `ChatPollBubbleCard`, Voice `1x/1.5x/2x` speed toggle, Jump-to-Latest floating pill, and DM draft character counter (`>180`) | `ui/FlagshipChatComponents.kt` | Firestore `messages.pollVotes` | `ADDED_V12_65` | Needs device visual check |
| Comments Flowing Multi-Color `Author` Badge | User Report (`v12.65.0`) | Created `AnimatedAuthorBadge()` with continuous rainbow gradient shift (`#FF2D55 → #FF9500 → #FACC15 → #10B981 → #0A84FF → #8B5CF6`) used on both top-level creator comments and nested replies | `ui/ModernCommentBottomSheet.kt` | UI animation | `ADDED_V12_65` | Needs visual check |
| Unified Story Share Icon & Owner Menu Links | User Report (`v12.65.0`) | Replaced generic `Icons.Filled.Send` / rotated `Icons.Default.Send` with exact `InstagramIcons.ShareOutline` matching Home Feed & Reels; added `Copy Story Link` (canonical `/story/{id}`) and `Copy Story Caption` in `StoryOwnerMoreBottomSheet` | `ui/StoryViewer.kt`, `ui/StoryManagementComponents.kt` | Clipboard / canonical URL | `ADDED_V12_65` | Needs visual check |
| 100% Native Compose Slippy Open World Map | R1 (10.1) + User Screenshot | Eliminated blank OEM `WebView` completely! Built `NativeSlippyOpenWorldMap` using `WebMercatorProjection` (`EPSG:3857`) + Coil `AsyncImage` (`User-Agent`, disk+memory cache) + per-tile failover (`Esri World_Street_Map` → `CartoDB Voyager` → `OpenStreetMap`; Dark: `CartoDB Dark Matter`; Sat: `Esri World_Imagery`), instant `WORLD_CONTINENT_POLYGONS` underlay, smooth pan/pinch zoom, and clickable GPS/user/reel pins | `ui/World3DMapScreen.kt`, `utils/WebMercatorProjection.kt`, `app/src/test/java/com/example/utils/MasterSpecCoreTest.kt` | Coil + Esri/CARTO/OSM tiles + Firestore pins | `FIXED_V12_64` | Needs re-test on user's phone |
| Story Viewer Reshared Reel Video Card, Mute & Unclipped Bottom Bar | R1 (05.1–05.3), R2 (00:18) + User Screenshot | Placed the single live `ExoPlayer` (`RESIZE_MODE_FIT`) cleanly INSIDE the shadowed rounded Reel card (`76%`, `9:15.5`) over an ambient gradient backdrop (zero wireframe box across faces, zero cropped meme text), added top-bar video Mute/Unmute toggle (`isStoryMuted`), and fixed bottom 6-item bar clipping (`navigationBarsPadding()` + `bottom = 36.dp` + `heightIn(min = 58.dp)`) | `ui/StoryViewer.kt` | Firestore `stories` + `videos` + `users` | `FIXED_V12_64` | Needs re-test on user's phone |
| Open World Map Header/Chips Fix | R1 (10.1) + User Screenshot | Fixed header truncation & washed-out `All (0)` chip contrast (`solid #0284C7` blue pill with white bold text) | `ui/World3DMapScreen.kt`, `app/src/test/java/com/example/V119FeaturesTest.kt`, `app/src/test/java/com/example/V120FeaturesTest.kt` | UI state | `FIXED_V12_63` | Confirmed crisp in user's `v12.63.0` screenshot |
| Chat Multi-Select `Delete for you ({n})` + `Undo` | R3 (11.4) | Added `Select messages` overflow action, per-row `Checkbox`, inline `"{n} selected"` + red `Delete for you ({n})` bar, confirmation dialog, and real `Undo` banner calling `SocialRepository.restoreChatMessagesForUser` (`FieldValue.arrayRemove`) | `ui/FlagshipChatComponents.kt`, `model/SocialRepository.kt` | Firestore `chats/{id}.deletedFor` | `REDESIGNED_V12_62` | Needs 2-account delete + undo check |
| Chat `Hide all` Session-Only Overlays | R1/R3 (11.6) | Added `Hide all emoji, stickers and drawings?` confirmation dialog, session-only hiding of sticker/GIF overlays, and `"Stickers & drawings hidden · Show"` restore pill | `ui/FlagshipChatComponents.kt` | Session state only | `REDESIGNED_V12_62` | Needs device check |
| Discover People Privacy-Safe Contacts Matching | R1 (07.5) | Local SHA-256 phone hashing (`ContactHashHelper`), explicit `Allow access` / `Don't allow access` consent dialog, chunked `phoneHash` query (never uploads raw numbers), connected flag, and `Disconnect` button | `ui/DiscoverPeopleScreen.kt`, `utils/ContactHashHelper.kt` | SharedPreferences + Firestore `users.phoneHash` | `REDESIGNED_V12_62` | Needs device permission check |
| CI Unit Test Wiring (`MasterSpecCoreTest`) | Spec 22 | Added `com.example.utils.MasterSpecCoreTest` (including new `ContactHashHelper` unit test) directly into `.github/workflows/build-apk.yml` | `.github/workflows/build-apk.yml`, `app/src/test/java/com/example/utils/MasterSpecCoreTest.kt` | GitHub Actions CI | `REDESIGNED_V12_62` | Runs automatically in CI |
| Floating Bottom Nav & Active Pill | R1–R5 | Redesigned `LiquidGlassDock` to clean charcoal (`#1A1F24`) / crisp white floating capsule (`v12.60.0`), widened active tab inner capsule pill in `IosNavIcon` (`alpha = 0.16f`, `14dp x 7dp`) | `ui/components/LiquidGlass.kt`, `ui/ShortsApp.kt` | Nav state | `REDESIGNED_V12_61` | Needs device screenshot |
| Chat `Draw anywhere` 5-Tool Canvas | R1, R3 | Full freehand overlay (`Pen`, `Arrow`, `Marker`, `Glow`, `Eraser`) + left thickness slider, Undo, Cancel, 8 color dots, `Save as sticker` (gallery PNG), magenta `Send` exporting transparent PNG | `ui/chat/ChatDrawAnywhereSheet.kt`, `ui/FlagshipChatComponents.kt` | Local PNG → preview/upload | `REDESIGNED_V12_61` | Needs device touch-draw check |
| Chat Send-with-Effect Picker & Gradient Bubbles | R3 | Composer magnifier button opens 4-effect picker (`[FX_HEARTS]`, `[FX_GIFT]`, `[FX_BLUE]`, `[FX_FIRE]`); bubbles render matching horizontal gradient + emoji badge + white text; tags stripped in previews | `ui/chat/ChatMessageEffectsSheet.kt`, `ui/FlagshipChatComponents.kt`, `ui/ChatUpgradesComponents.kt` | Firestore message text prefix | `REDESIGNED_V12_61` | Needs 2-account chat check |
| Dedicated In-App `Message {name}` Camera | R1 | CameraX overlay with `Create / Boomerang / Layout / Photo` modes, flash, front/back flip, 4-corner QR guide frame, real JPEG capture (falls back cleanly when `CAMERA` permission denied) | `ui/chat/MessageCameraScreen.kt`, `ui/FlagshipChatComponents.kt` | Local JPEG → preview/upload | `REDESIGNED_V12_61` | Needs physical camera check |
| Chat Media Picker `Cutouts` & `Music` Tabs | R1 | Added `Cutouts` & `Music` tabs (`Stickers \| Cutouts \| Music \| GIFs \| Emojis`) wired to real `CutoutStudio` modal (image picker → cutout PNG preview) and `AudioPickerSheet` (sends clickable spinning-vinyl `shared_audio` message) | `ui/SocialMediaPicker.kt`, `ui/FlagshipChatComponents.kt` | Firestore `shared_audio` / cutout PNG | `REDESIGNED_V12_61` | Needs device check |
| Story Viewers Live Search | R1 | Added search bar inside `StoryViewersBottomSheet` prefetching viewer profiles and filtering live by username/displayName | `ui/StoryViewer.kt` | Firestore `stories/{id}` + `users` | `REDESIGNED_V12_61` | Needs multi-viewer check |
| World Map 3-Way Layers (`Light / Dark / Satellite`) | R1 | Added Esri `World_Dark_Gray_Base` & `World_Dark_Gray_Reference` layers; top-bar toggle cycles **Light → Dark → Satellite** | `ui/World3DMapScreen.kt` | WebView Leaflet tiles | `REDESIGNED_V12_61` | Needs device map check |
| Comments Incremental Reply Pagination | R7 | Added `"View {n} previous replies"` pagination (initial 3, +5 per tap, then `"Hide replies"`) | `ui/ModernCommentBottomSheet.kt` | Firestore comments | `REDESIGNED_V12_61` | Needs thread check |
| Editor Aspect Ratio Labels | R5 | Aligned `AspectRatioPreset` labels to `Portrait (9:16)`, `Portrait`, `Square` | `ui/editor/EditorModels.kt` | Editor state | `REDESIGNED_V12_61` | Needs visual check |
| Collab Stacked Avatars | R1 | Dual overlapping avatars (25dp top-left + 25dp bottom-right with background ring) in post header | `ui/HomeFeedScreen.kt` | Post `collaborators` | `REDESIGNED_V12_60` | Needs device screenshot |
| Feed Interest Card | R1 | Inline `"Are you interested in this post?"` (`×`, `Not interested`, `Interested`) every 5th post | `ui/HomeFeedScreen.kt` | SharedPreferences + Firestore `feed_feedback` | `REDESIGNED_V12_60` | Needs device check |
| `"In this video"` Sheet | R1 | Replaced 3-chip overlay with full `ModalBottomSheet` listing creator, collaborators, and tagged handles with individual profile navigation | `ui/HomeFeedScreen.kt` | Post `collaborators` & tags | `REDESIGNED_V12_60` | Needs device check |
| Upload Bar below Stories | R5 | Mounted durable `"Posting to @handle..."` thin progress bar with Retry/Dismiss directly below `OriginalStoryTray` | `ui/HomeFeedScreen.kt` | `GlobalUploadManager` | `REDESIGNED_V12_60` | Needs device upload check |
| Long-Press Drag Quick Share | R2 | Added `onLongClick` to `InstagramShareButton` + horizontal drag-to-select hover magnification (`1.28x`) + floating `@handle` pill + haptic + centered `Sent` overlay | `ui/InstagramActionMicroAnimations.kt`, `ui/InstagramQuickActions.kt`, `ui/HomeFeedScreen.kt` | Firestore DM + share count | `REDESIGNED_V12_60` | Needs touch-drag check on device |
| Repost + Undo + Rotating Prompt | R1 | Wired `onShowRepostToast?.invoke { undoRepost }` in Home Feed + rotating prompt pill (`Drop an emoji…`, `Add a thought…`, `Tag a friend…`) | `ui/HomeFeedScreen.kt`, `ui/InstagramActionMicroAnimations.kt` | Firestore repost write/delete | `FIXED_V12_59` | Needs 2-account check |
| Real Saved Collections | R1 | Connected Home bookmark picker to `FlagshipFeaturesRepository.listenCollections` / `createCollection` + `savedPosts` | `ui/HomeFeedScreen.kt` | Firestore `saved_collections` / `savedPosts` | `FIXED_V12_59` | Needs device check |
| Comments: Dislike, Blue Send, Search, Optimistic `"Posting…"` | R1, R7 | Exclusive thumbs-down vs like (`CommentReactionRules`), clickable `Search · {topic}` (both `ModernCommentBottomSheet` & `VideoFeedScreen`), blue `#0095F6` up-arrow pill, optimistic `"Posting…"` row with failure toast | `ui/ModernCommentBottomSheet.kt`, `ui/VideoFeedScreen.kt`, `utils/CommentReactionRules.kt` | Firestore comments | `REDESIGNED_V12_60` | Needs 2-account real-time check |
| Story Viewer: Add Yours, Watch Full Reel, Mention, Timer Pause | R1, R2 | Wired `onAddYoursClick`, explicit `Watch full reel` pill, own-story `Mention` button + hidden mentions dialog, complete `sheetOpen` pause guard | `ui/StoryViewer.kt` | Firestore `hiddenMentionUsernames` | `FIXED_V12_59` | Needs 2-account check |
| Reels Friends Caught-Up | R1 | Redesigned `FriendsFeedEmptyState` to `"You're all caught up with reels your friends are into."` + `"See more reels"` button switching to `FOR_YOU` | `ui/VideoFeedScreen.kt` | `VideoViewModel` | `REDESIGNED_V12_60` | Needs device check |
| Reels Nearby Honesty | R1 | Replaced Toast-only `"Near You"` stub with `"Explore Nearby on Map"` → `world_map` | `ui/VideoFeedScreen.kt` | Nav route | `FIXED_V12_59` | Needs device check |
| Discover Bar | R1 | `"Search with AI"` placeholder + Saved bookmark icon opening `saved_posts` | `ui/DiscoverScreen.kt` | Nav route | `FIXED_V12_59` | Needs device check |
| Profile Tab & QR | R1, R4 | Renamed `Mentions` → `Tagged` (updated `AppCrashAuditTest`), added 5 QR gradient palettes + `Save QR code` gallery export | `ui/ProfileScreen.kt`, `app/src/test/java/com/example/AppCrashAuditTest.kt` | `QrCodeGenerator` | `FIXED_V12_59` | Needs device gallery save check |
| Notifications Headers | R3 | Aligned section headers to `Featured`, `Last 7 days`, `Older` in both Notification Center screens | `ui/NotificationCenterScreen.kt`, `ui/FlagshipNotificationCenter.kt` | Firestore notifications | `FIXED_V12_59` | Needs device check |
| Session-Revoked `"Error"` Modal | R6 | Replaced toast-only revoke response with centered `"Error"` modal prompting re-login | `ui/security/AccountSecurityScreen.kt` | `AccountSecurityViewModel` | `REDESIGNED_V12_60` | Needs 2-device revoke check |
| Notes `Map` Tile & Quick `👀` | R1 | Added `Map` tile + `New` badge in Notes tray + `👀` / `🥰` quick reactions | `ui/NotesComponents.kt` | Nav + Firestore notes | `FIXED_V12_59` | Needs 2-account check |
| Friend Map Onboarding & Privacy | R1 | `"See what everyone's up to"` onboarding, `"Who can see your location"` (default **`No one`**), approximate ~1.1km rounding, 24h auto-expiry, instant `Stop sharing` | `ui/World3DMapScreen.kt`, `utils/MapLocationPrivacy.kt` | Firestore user map prefs | `FIXED_V12_59` | Needs 2-device GPS check |
| Chat Unsend, Copy, Purple Waveform & Spinning Vinyl | R1, R3 | Renamed `"Delete for everyone"` → **`Unsend`**, `"Delete for me"` → **`Delete for you`**, added **Copy** action, purple `#8B5CF6` voice waveform, spinning vinyl `SharedTrackCard` | `ui/FlagshipChatComponents.kt`, `ui/SharedTrack.kt` | Firestore messages | `REDESIGNED_V12_60` | Needs 2-account check |
| Incoming Call Actions, Warning Banner & Post-Call Feedback | R4 | Notification **Answer/Decline** launching `CallActivity`, live `mediaError` hint banner, post-call **`Good` / `Not good`** dialog saved to `call_feedback` | `service/SocialIndiaMessagingService.kt`, `MainActivity.kt`, `ui/CallActivity.kt` | FCM + Firestore `call_feedback` | `FIXED_V12_59` | **Needs real 2-device call test** |
| Audio Mini-Player Trim Shortcut | R8 | Added scissors (`ContentCut`) trim icon inside `AudioMiniPlayer` | `ui/components/AudioPickerSheet.kt` | Audio picker state | `REDESIGNED_V12_60` | Needs device check |
| Gallery 4-Col + 13 Edit Sliders | R5 | `GridCells.Fixed(4)` + added `Lux`, `Structure`, `Color`, `Highlights`, `Shadows`, `Tilt Shift` to `ColorAdjustments`, `ColorMatrix`, and UI sheet | `ui/CustomGalleryScreen.kt`, `ui/editor/EditorModels.kt`, `ui/editor/EditorToolSheetsA.kt` | Editor state | `FIXED_V12_59` | Needs visual check |
| Reel Timeline Direct Lanes | R8 | Always-visible **`+ Add audio`** & **`+ Add text`** lane pills directly under clip strip | `ui/editor/EditorTimelineBar.kt` | Editor state | `REDESIGNED_V12_60` | Needs device check |
| Upload `MoreOptionsBottomSheet` Persistence | R5 | Hoisted `PostMoreOptionsState` end-to-end (`allowComments`, `allowReuse`, `visualSearch`, `highQualityUpload`, `saveCopyToDevice`, `aiGeneratedLabel`, `includeWatermark`, `postOnlyToProfile`, `hideShareCounts`, `altText`) | `ui/UploadScreen.kt`, `model/GlobalUploadManager.kt`, `worker/MediaUploadWorker.kt`, `repository/PostRepository.kt` | Firestore `posts` | `FIXED_V12_59` | Needs upload + Firestore check |
| Plus Honesty | R1 | Removed unimplemented claims (`48h stories`, `6 pinned posts`, `rewatch counts`) | `ui/HomeFeedScreen.kt`, `ui/VerificationBadge.kt` | `PlusStatus.kt` | `FIXED_V12_59` | Needs device check |
| Settings Search, Accessibility Persistence & Exact R1 Groups | R1 | Live search bar, persistent `AccessibilityPreferences` (`fontScale` + `highContrast`), exact R1 group titles (`Your account`, `Your app and media`, `Your insights and tools`, `How you use Social India`, `How others can interact with you`, `Who can see your content`, `What you see`, `More info and support`), dynamic version label | `ui/SettingsScreen.kt`, `utils/AccessibilityPreferences.kt`, `MyApplication.kt`, `MainActivity.kt`, `ui/theme/Theme.kt` | SharedPreferences + Firestore | `REDESIGNED_V12_60` | Needs device check |

---

## Remaining Features Still `MISSING` / `PARTIAL` (Next Iterations)
- **Server-side `phoneHash` population** during phone verification/profile update so Discover People contact matching finds verified users automatically (client hashing + query ready)
- **`Draw anywhere` vector-anchored overlay sync & live sticker insertion into sticker tray** (R1/R3 — currently saves transparent PNG to gallery + sends PNG message)
- **Message Camera live Boomerang forward/reverse loop, Layout multi-shot grid & QR auto-decode** (R1 — currently CameraX mode UI + QR guide frame + real JPEG capture)
- **Social India Plus remaining 16 server/client-enforced entitlements** (only App Icon #16 is active; story viewer search added in `v12.61.0`)

## Externally Blocked / Unresolved
- **Render Token04 (`ZEGO_SERVER_SECRET`, `ZEGO_CALLBACK_SECRET`)**: Still `zegoTokenConfigured: false` on `/health`; app auto-works via encrypted CI `ZEGO_APP_ID` + `ZEGO_APP_SIGN`.
- **Spotify OAuth**, **Facebook/WhatsApp official linking APIs**, **Google Play Billing**, **ZEGO Effects AR SDK**: require external credentials/approvals.
- **`STAR PIC` / `WHAT'S THE MOOD` right-edge tab**: unresolved OS/third-party floating overlay outside the app.
