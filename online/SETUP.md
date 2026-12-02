# One-off setup

## Cloudflare (free plan, no card needed)

1. Go to https://dash.cloudflare.com/sign-up and sign up with your email. Pick the **Free** plan if asked, and verify your email.
2. In the left menu open **Compute (Workers)** (called **Workers & Pages** on some accounts). The first time, Cloudflare asks you to choose a **workers.dev subdomain**. Pick something short, for example `sammccormick`. The game will then live at `https://tile-table.<subdomain>.workers.dev`.
3. On that same page, find **Account ID** in the right-hand column and copy it.
4. Top right, open your profile icon > **My Profile** > **API Tokens** > **Create Token**. Use the **Edit Cloudflare Workers** template. Under **Account Resources** choose *Include* and your account. Under **Zone Resources** choose *All zones*. Then **Continue to summary** > **Create Token**, and copy the token. Cloudflare shows it only once.

## GitHub

5. Open https://github.com/sammccormick61/tile-table/settings/secrets/actions and click **New repository secret** twice:
   - Name `CLOUDFLARE_API_TOKEN`, value: the token from step 4.
   - Name `CLOUDFLARE_ACCOUNT_ID`, value: the Account ID from step 3.

Never paste the token into a chat. Once both secrets are in, each change merged to `online/server` or `online/web` deploys automatically.

On the free plan Cloudflare never bills you: if a daily limit were ever reached, further requests that day fail until midnight UTC.
