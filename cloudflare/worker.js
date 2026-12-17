/**
 * AlSalama Custody - Firebase Custom Token issuer.
 *
 * Secrets configured in Cloudflare (never commit them):
 *   EMPLOYEE_CODES_JSON
 *   FIREBASE_SERVICE_ACCOUNT_JSON
 *
 * Login is intentionally code-based. The employee code is checked here,
 * outside the APK, and a Firebase custom token is returned only on success.
 */
const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store, no-cache, must-revalidate",
  "pragma": "no-cache"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

function base64Url(bytes) {
  let binary = "";
  for (const byte of new Uint8Array(bytes)) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function encodeJson(value) {
  return base64Url(new TextEncoder().encode(JSON.stringify(value)));
}

function pemToBytes(pem) {
  const body = pem
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s/g, "");
  const binary = atob(body);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

async function createFirebaseCustomToken(serviceAccount, account) {
  const now = Math.floor(Date.now() / 1000);
  const header = {
    alg: "RS256",
    typ: "JWT",
    ...(serviceAccount.private_key_id ? { kid: serviceAccount.private_key_id } : {})
  };
  const payload = {
    iss: serviceAccount.client_email,
    sub: serviceAccount.client_email,
    aud: "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit",
    iat: now,
    exp: now + 3600,
    uid: account.uid,
    claims: {
      app_access: true,
      employee_name: account.employeeName
    }
  };

  const unsigned = encodeJson(header) + "." + encodeJson(payload);
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToBytes(serviceAccount.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(unsigned)
  );
  return unsigned + "." + base64Url(signature);
}


const RESET_COLLECTIONS = ["expenses","custody_transactions","custody_periods","worker_advances","worker_advance_archives"];
const RESET_CONFIRMATION = "تصفير بيانات مصنع السلامة";
function decodeJwtPayload(token) {
  const part = token.split(".")[1] || "";
  const binary = atob(part.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - part.length % 4) % 4));
  return JSON.parse(new TextDecoder().decode(Uint8Array.from(binary, c => c.charCodeAt(0))));
}
async function resetGoogleToken(sa) {
  const now = Math.floor(Date.now()/1000);
  const h = encodeJson({alg:"RS256",typ:"JWT",...(sa.private_key_id?{kid:sa.private_key_id}:{})});
  const p = encodeJson({iss:sa.client_email,scope:"https://www.googleapis.com/auth/datastore",aud:"https://oauth2.googleapis.com/token",iat:now,exp:now+3600});
  const unsigned=h+"."+p;
  const key=await crypto.subtle.importKey("pkcs8",pemToBytes(sa.private_key),{name:"RSASSA-PKCS1-v1_5",hash:"SHA-256"},false,["sign"]);
  const sig=await crypto.subtle.sign("RSASSA-PKCS1-v1_5",key,new TextEncoder().encode(unsigned));
  const response=await fetch("https://oauth2.googleapis.com/token",{method:"POST",headers:{"content-type":"application/x-www-form-urlencoded"},body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion:unsigned+"."+base64Url(sig)})});
  if(!response.ok) throw new Error("google_auth_failed");
  return (await response.json()).access_token;
}
function resetBase(projectId) { return "https://firestore.googleapis.com/v1/projects/"+projectId+"/databases/(default)/documents"; }
async function resetFs(token,url,options={}) {
  const r=await fetch(url,{...options,headers:{Authorization:"Bearer "+token,"content-type":"application/json",...(options.headers||{})}});
  const raw=await r.text(); let data={}; try{data=raw?JSON.parse(raw):{};}catch{}
  if(!r.ok){const e=new Error("firestore_"+r.status);e.status=r.status;e.data=data;throw e;} return data;
}
async function verifyResetAdmin(request,env,projectId) {
  const auth=request.headers.get("Authorization")||"", idToken=auth.startsWith("Bearer ")?auth.slice(7):"";
  if(!idToken) throw new Error("unauthorized");
  const check=await fetch(resetBase(projectId)+"/expenses?pageSize=1",{headers:{Authorization:"Bearer "+idToken}});
  if(!check.ok) throw new Error("unauthorized");
  const c=decodeJwtPayload(idToken), now=Math.floor(Date.now()/1000);
  if(c.aud!==projectId || c.iss!=="https://securetoken.google.com/"+projectId ||
    !c.sub || Number(c.exp||0)<=now || c.app_access!==true ||
    c.employee_name!=="عمرو سامي" || c.sub!==env.RESET_ADMIN_UID) throw new Error("forbidden");
  return {uid:c.sub};
}
async function listResetDocs(projectId,token,collection) {
  const docs=[]; let page="";
  do {
    const u=new URL(resetBase(projectId)+"/"+collection);u.searchParams.set("pageSize","200");if(page)u.searchParams.set("pageToken",page);
    const d=await resetFs(token,u.toString());docs.push(...(d.documents||[]));page=d.nextPageToken||"";
  } while(page);
  return docs;
}
async function getResetCounts(projectId,token) {
  const result={};for(const c of RESET_COLLECTIONS)result[c]=(await listResetDocs(projectId,token,c)).length;return result;
}
async function createResetDoc(projectId,token,collection,id,fields) {
  return resetFs(token,resetBase(projectId)+"/"+collection+"/"+id+"?currentDocument.exists=false",{method:"PATCH",body:JSON.stringify({fields})});
}
async function auditReset(projectId,token,admin,status,counts,detail) {
  const fields={actorUid:{stringValue:admin.uid},actorName:{stringValue:"عمرو سامي"},action:{stringValue:"full_reset"},status:{stringValue:status},createdAt:{timestampValue:new Date().toISOString()},detail:{stringValue:String(detail||"").slice(0,500)},counts:{mapValue:{fields:Object.fromEntries(Object.entries(counts||{}).map(([k,v])=>[k,{integerValue:String(v)}]))}}};
  await createResetDoc(projectId,token,"_admin_reset_audit",crypto.randomUUID(),fields);
}
async function deleteResetDocs(projectId,token,collection) {
  let total=0;
  while(true) {
    const u=new URL(resetBase(projectId)+"/"+collection);u.searchParams.set("pageSize","200");
    const page=await resetFs(token,u.toString()), docs=page.documents||[];
    if(!docs.length)break;
    const batchResult=await resetFs(token,resetBase(projectId)+":batchWrite",{method:"POST",body:JSON.stringify({writes:docs.map(d=>({delete:d.name}))})});
    const failed=(batchResult.status||[]).filter(s=>s.code && s.code!==0);
    if(failed.length) throw new Error("batch_delete_partial_failure");
    total+=docs.length;
  }
  return total;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ ok: true, service: "alsalama-auth" });
    }

    // Reports configuration readiness without exposing secret values.
    if (url.pathname === "/status" && request.method === "GET") {
      let employeesConfigured = false;
      let serviceAccountJsonPresent = false;
      let serviceAccountJsonValid = false;
      let hasClientEmail = false;
      let hasPrivateKey = false;
      let hasProjectId = false;
      let privateKeyLooksPem = false;
      try {
        const accounts = JSON.parse(env.EMPLOYEE_CODES_JSON || "null");
        employeesConfigured = !!accounts && typeof accounts === "object" && !Array.isArray(accounts) && Object.keys(accounts).length > 0;
      } catch {}
      try {
        const rawServiceAccount = env.FIREBASE_SERVICE_ACCOUNT_JSON || "";
        serviceAccountJsonPresent = rawServiceAccount.trim().length > 0;
        const serviceAccount = JSON.parse(rawServiceAccount || "null");
        serviceAccountJsonValid = !!serviceAccount && typeof serviceAccount === "object" && !Array.isArray(serviceAccount);
        hasClientEmail = serviceAccountJsonValid && typeof serviceAccount.client_email === "string" && serviceAccount.client_email.length > 0;
        hasPrivateKey = serviceAccountJsonValid && typeof serviceAccount.private_key === "string" && serviceAccount.private_key.length > 0;
        hasProjectId = serviceAccountJsonValid && typeof serviceAccount.project_id === "string" && serviceAccount.project_id.length > 0;
        privateKeyLooksPem = hasPrivateKey && serviceAccount.private_key.includes("-----BEGIN PRIVATE KEY-----") && serviceAccount.private_key.includes("-----END PRIVATE KEY-----");
      } catch {}
      const serviceAccountConfigured = serviceAccountJsonValid && hasClientEmail && hasPrivateKey && hasProjectId;
      return json({
        ok: employeesConfigured && serviceAccountConfigured,
        service: "alsalama-auth",
        checks: {
          employeeCodesConfigured: employeesConfigured,
          firebaseServiceAccountConfigured: serviceAccountConfigured,
          serviceAccountJsonPresent,
          serviceAccountJsonValid,
          hasClientEmail,
          hasPrivateKey,
          hasProjectId,
          privateKeyLooksPem
        }
      });
    }

    // Simple same-origin login tester. The token is never rendered or logged.
    if (url.pathname === "/test" && request.method === "GET") {
      const page = `<!doctype html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="theme-color" content="#123c32"><title>اختبار دخول العهدة</title>
<style>
*{box-sizing:border-box}body{margin:0;min-height:100vh;display:grid;place-items:center;padding:20px;background:linear-gradient(145deg,#0d2824,#174b3e);font-family:Tahoma,Arial,sans-serif;color:#172b27}.card{width:min(100%,420px);background:#fff;border-radius:22px;padding:26px;box-shadow:0 18px 55px #0004}.mark{width:54px;height:54px;border-radius:16px;background:#e7f3ed;color:#176344;display:grid;place-items:center;font-size:27px;margin-bottom:16px}h1{font-size:22px;margin:0 0 8px}p{color:#66736e;font-size:14px;line-height:1.7;margin:0 0 22px}label{display:block;font-weight:bold;font-size:14px;margin-bottom:9px}input{width:100%;height:54px;border:1px solid #ccd8d2;border-radius:12px;padding:0 15px;font-size:22px;letter-spacing:5px;text-align:center;outline:none}input:focus{border-color:#23845d;box-shadow:0 0 0 3px #23845d22}button{width:100%;height:52px;margin-top:16px;border:0;border-radius:12px;background:#176344;color:#fff;font-size:16px;font-weight:bold;cursor:pointer}button:disabled{opacity:.6}.result{display:none;margin-top:16px;padding:13px;border-radius:12px;font-size:14px;line-height:1.7;overflow-wrap:anywhere}.ok{display:block;background:#e8f6ed;color:#176344}.err{display:block;background:#fff0ee;color:#a12d25}.hint{font-size:12px;text-align:center;margin:17px 0 0;color:#87918c}
</style></head><body><main class="card"><div class="mark">✓</div><h1>اختبار تسجيل الدخول</h1><p>أدخل كود الموظف لاختبار الاتصال بخدمة العهدة. لن يتم عرض رمز الدخول السري على الصفحة.</p><form id="form"><label for="code">كود الموظف</label><input id="code" inputmode="numeric" autocomplete="off" maxlength="6" minlength="4" pattern="[0-9]{4,6}" placeholder="••••" required><button id="submit" type="submit">اختبار الدخول</button></form><div id="result" class="result" role="status" aria-live="polite"></div><div class="hint">مصنع السلامة · خدمة التحقق الآمن</div></main>
<script>
const form=document.getElementById('form'),code=document.getElementById('code'),btn=document.getElementById('submit'),result=document.getElementById('result');
form.addEventListener('submit',async e=>{e.preventDefault();const value=code.value.trim();if(!/^[0-9]{4,6}$/.test(value)){result.className='result err';result.textContent='الكود يجب أن يتكون من 4 إلى 6 أرقام.';return}btn.disabled=true;btn.textContent='جارٍ الاختبار...';result.className='result';result.textContent='';try{const response=await fetch('/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({code:value})});const data=await response.json();if(response.ok&&data.customToken){result.className='result ok';result.textContent='تم التحقق بنجاح ✓ مرحبًا '+(data.employeeName||'بك')+' — خدمة الدخول تعمل بشكل صحيح.';code.value='';}else{const messages={invalid_code:'كود الموظف غير صحيح أو غير مسجل.',invalid_request:'بيانات الطلب غير مكتملة.',server_configuration_error:'يوجد خطأ في إعدادات الخدمة.',token_creation_failed:'تعذر إنشاء رمز الدخول؛ راجع إعدادات Firebase.',too_many_attempts:'محاولات كثيرة. انتظر قليلًا ثم حاول مرة أخرى.'};result.className='result err';result.textContent=messages[data.error]||('فشل الاختبار (HTTP '+response.status+').');}}catch(err){result.className='result err';result.textContent='تعذر الاتصال بالخدمة. تحقق من الإنترنت ثم أعد المحاولة.';}finally{btn.disabled=false;btn.textContent='اختبار الدخول';}});
</script></body></html>`;
      return new Response(page, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
    }



    if (url.pathname === "/admin-reset/preview" && request.method === "POST") {
      let stage="configuration";
      try {
        const sa=JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON||"{}"), projectId=sa.project_id;
        if(!projectId||!env.RESET_ADMIN_UID)return json({error:"server_configuration_error"},500);
        stage="verify_admin";
        const admin=await verifyResetAdmin(request,env,projectId);
        stage="google_service_account_auth";
        const token=await resetGoogleToken(sa);
        stage="read_financial_collections";
        const counts=await getResetCounts(projectId,token), challengeId=crypto.randomUUID(), expiresAt=Date.now()+300000;
        stage="save_preview_challenge";
        await createResetDoc(projectId,token,"_admin_reset_challenges",challengeId,{
          uid:{stringValue:admin.uid},createdAt:{timestampValue:new Date().toISOString()},
          expiresAt:{integerValue:String(expiresAt)},used:{booleanValue:false},
          counts:{mapValue:{fields:Object.fromEntries(Object.entries(counts).map(([k,v])=>[k,{integerValue:String(v)}]))}}
        });
        return json({ok:true,challengeId,expiresAt,counts,confirmation:RESET_CONFIRMATION});
      } catch(e) {
        console.error({event:"admin_reset_preview_failed",stage,reason:e.message||"unknown",upstreamStatus:e.status||null,upstreamCode:e.data?.error?.status||e.data?.error?.code||null});
        const s=e.message==="unauthorized"?401:e.message==="forbidden"?403:e.status===409?409:500;
        return json({error:s===500?"preview_failed":e.message,stage},s);
      }
    }

    if (url.pathname === "/admin-reset/execute" && request.method === "POST") {
      let projectId="",token="",admin=null,lock=false,counts={};
      try {
        const body=await request.json(), challengeId=typeof body?.challengeId==="string"?body.challengeId:"";
        if(!/^[a-f0-9-]{36}$/i.test(challengeId)||body?.confirmation!==RESET_CONFIRMATION)return json({error:"invalid_confirmation"},400);
        const sa=JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON||"{}");projectId=sa.project_id;
        if(!projectId||!env.RESET_ADMIN_UID)return json({error:"server_configuration_error"},500);
        admin=await verifyResetAdmin(request,env,projectId);token=await resetGoogleToken(sa);
        const challengeUrl=resetBase(projectId)+"/_admin_reset_challenges/"+challengeId;
        const challenge=await resetFs(token,challengeUrl), f=challenge.fields||{};
        if(f.uid?.stringValue!==admin.uid||f.used?.booleanValue===true||Number(f.expiresAt?.integerValue||0)<Date.now())return json({error:"challenge_expired_or_used"},409);
        await resetFs(token,challengeUrl+"?updateMask.fieldPaths=used&currentDocument.updateTime="+encodeURIComponent(challenge.updateTime),{method:"PATCH",body:JSON.stringify({fields:{used:{booleanValue:true}}})});
        await createResetDoc(projectId,token,"_admin_reset_locks","active",{active:{booleanValue:true},startedAt:{timestampValue:new Date().toISOString()},actorUid:{stringValue:admin.uid}});
        lock=true;
        counts=await getResetCounts(projectId,token);
        const deleted={};for(const c of RESET_COLLECTIONS)deleted[c]=await deleteResetDocs(projectId,token,c);
        await auditReset(projectId,token,admin,"success",deleted,"Selected financial records deleted; employee/master data and device tokens preserved.");
        await resetFs(token,resetBase(projectId)+"/_admin_reset_locks/active",{method:"DELETE"});lock=false;
        return json({ok:true,deleted});
      } catch(e) {
        console.error({event:"admin_reset_execute_failed",reason:e.message||"unknown"});
        if(projectId&&token&&admin){try{await auditReset(projectId,token,admin,"failed",counts,e.message||"unknown");}catch{}}
        if(lock&&projectId&&token){try{await resetFs(token,resetBase(projectId)+"/_admin_reset_locks/active",{method:"DELETE"});}catch{}}
        const s=e.message==="unauthorized"?401:e.message==="forbidden"?403:e.status===409?409:500;
        return json({error:s===500?"reset_failed":e.message},s);
      }
    }

    // Send a push notification after the app confirms that an event was saved.
    // The Firebase ID token is validated by Firestore itself before it is trusted.
    if (url.pathname === "/notify" && request.method === "POST") {
      console.log({ event: "notify_started", method: request.method });
      try {
        const authHeader = request.headers.get("Authorization") || "";
        const idToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7) : "";
        if (!idToken) return json({ error: "unauthorized" }, 401);
        const body = await request.json();
        const eventType = body?.eventType;
        const documentId = typeof body?.documentId === "string" ? body.documentId : "";
        const collections = { expense: "expenses", funding: "custody_transactions", settlement: "custody_periods" };
        const collection = collections[eventType];
        if (!collection || !/^[a-zA-Z0-9_-]{1,128}$/.test(documentId)) return json({ error: "invalid_request" }, 400);

        const serviceAccount = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON || "{}");
        const projectId = serviceAccount.project_id;
        if (!projectId || !serviceAccount.client_email || !serviceAccount.private_key) {
          return json({ error: "server_configuration_error" }, 500);
        }

        // Firestore validates the Firebase ID token and enforces the existing employee rules.
        const eventUrl = `https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents/${collection}/${documentId}`;
        const eventResponse = await fetch(eventUrl, { headers: { Authorization: `Bearer ${idToken}` } });
        if (!eventResponse.ok) {
          console.error({ event: "notify_event_read_failed", status: eventResponse.status });
          return json({ error: "event_not_accessible" }, 403);
        }
        const eventDoc = await eventResponse.json();
        const fields = eventDoc.fields || {};
        const employeeName = (fields.employeeName?.stringValue || "").trim();
        const createdBy = (fields.createdBy?.stringValue || "").trim();
        const eventEmployee = (fields.employeeName?.stringValue || "").trim();
        if (!employeeName || !createdBy) return json({ error: "invalid_event" }, 400);

        // Decode claims only after Firestore has accepted the ID token.
        const encodedPayload = idToken.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
        const payloadBinary = atob(encodedPayload + "=".repeat((4 - encodedPayload.length % 4) % 4));
        const payloadBytes = Uint8Array.from(payloadBinary, char => char.charCodeAt(0));
        const tokenPayload = JSON.parse(new TextDecoder("utf-8").decode(payloadBytes));
        const callerName = tokenPayload.employee_name || "";
        if (!callerName || createdBy !== callerName) {
          console.error({
            event: "notify_owner_mismatch",
            eventType,
            callerNamePresent: Boolean(callerName),
            createdByPresent: Boolean(createdBy),
            namesMatch: Boolean(callerName) && createdBy === callerName,
            callerName,
            createdBy
          });
          return json({ error: "event_owner_mismatch" }, 403);
        }
        if (eventType === "funding" && fields.type?.stringValue !== "funding") return json({ error: "invalid_event" }, 400);
        if (eventType === "settlement" && callerName !== "سامي هنداوي") return json({ error: "forbidden" }, 403);

        let recipients = [];
        if (eventType === "expense") recipients = ["سامي هنداوي", "عمرو سامي", "عبدالله"];
        if (eventType === "funding") recipients = [eventEmployee];
        if (eventType === "settlement") recipients = ["سامي هنداوي", eventEmployee];
        recipients = [...new Set(recipients)];

        // Obtain a short-lived Google access token. Cache it in this Worker isolate.
        const now = Math.floor(Date.now() / 1000);
        if (!globalThis.__salamaGoogleToken || globalThis.__salamaGoogleToken.exp <= now + 60) {
          const assertionHeader = encodeJson({ alg: "RS256", typ: "JWT", ...(serviceAccount.private_key_id ? { kid: serviceAccount.private_key_id } : {}) });
          const assertionPayload = encodeJson({
            iss: serviceAccount.client_email,
            scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging",
            aud: "https://oauth2.googleapis.com/token",
            iat: now,
            exp: now + 3600
          });
          const unsigned = assertionHeader + "." + assertionPayload;
          const signingKey = await crypto.subtle.importKey("pkcs8", pemToBytes(serviceAccount.private_key),
            { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
          const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", signingKey, new TextEncoder().encode(unsigned));
          const assertion = unsigned + "." + base64Url(signature);
          const oauthResponse = await fetch("https://oauth2.googleapis.com/token", {
            method: "POST",
            headers: { "content-type": "application/x-www-form-urlencoded" },
            body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion })
          });
          if (!oauthResponse.ok) {
            console.error({ event: "notify_google_auth_failed", status: oauthResponse.status });
            return json({ error: "google_auth_failed" }, 502);
          }
          const oauth = await oauthResponse.json();
          globalThis.__salamaGoogleToken = { value: oauth.access_token, exp: now + Number(oauth.expires_in || 3600) };
        }
        const googleToken = globalThis.__salamaGoogleToken.value;

        // Read every registered device page so workers are never skipped when
        // the device_tokens collection grows beyond the first 100 documents.
        const deviceTokens = [];
        let pageToken = "";
        do {
          const tokenUrl = new URL(`https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents/device_tokens`);
          tokenUrl.searchParams.set("pageSize", "100");
          if (pageToken) tokenUrl.searchParams.set("pageToken", pageToken);
          const tokenResponse = await fetch(tokenUrl.toString(), {
            headers: { Authorization: `Bearer ${googleToken}` }
          });
          if (!tokenResponse.ok) {
            console.error({ event: "notify_token_lookup_failed", status: tokenResponse.status });
            return json({ error: "token_lookup_failed" }, 502);
          }
          const tokenData = await tokenResponse.json();
          for (const doc of tokenData.documents || []) {
            const registeredName = (doc.fields?.employeeName?.stringValue || "").trim();
            const token = doc.fields?.token?.stringValue || "";
            if (recipients.includes(registeredName) && token) deviceTokens.push(token);
          }
          pageToken = tokenData.nextPageToken || "";
        } while (pageToken);
        const uniqueDeviceTokens = [...new Set(deviceTokens)];
        if (!uniqueDeviceTokens.length) {
          console.warn({ event: "notify_no_registered_devices", recipients });
          return json({ ok: true, sent: 0, reason: "no_registered_devices" });
        }

        const amount = Number(fields.amount?.doubleValue ?? fields.amount?.integerValue ?? 0);
        let title = "مصنع السلامة";
        let message = "تم تسجيل حركة جديدة.";
        if (eventType === "expense") {
          title = "مصروف جديد";
          message = `تم تسجيل مصروف ${employeeName} بقيمة ${amount.toLocaleString("en-US")} جنيه.`;
        } else if (eventType === "funding") {
          title = "تمويل عهدة";
          message = `تم تمويل عهدتك بمبلغ ${amount.toLocaleString("en-US")} جنيه.`;
        } else {
          title = "تصفية عهدة";
          message = `تمت تصفية عهدة ${employeeName} بنجاح.`;
        }

        let sent = 0;
        let failed = 0;
        for (const token of uniqueDeviceTokens) {
          const fcmResponse = await fetch(`https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`, {
            method: "POST",
            headers: { Authorization: `Bearer ${googleToken}`, "content-type": "application/json" },
            body: JSON.stringify({ message: {
              token,
              // Data-only high-priority delivery lets the app build the notification
              // itself and play its original Salama tone in foreground and background.
              data: { eventType, documentId, employeeName, title, body: message },
              android: {
                priority: "HIGH"
              }
            } })
          });
          if (fcmResponse.ok) {
            sent++;
          } else {
            failed++;
            let fcmError = {};
            try { fcmError = await fcmResponse.json(); } catch {}
            console.error({
              event: "notify_fcm_rejected",
              httpStatus: fcmResponse.status,
              errorStatus: fcmError.error?.status || "UNKNOWN",
              errorCode: fcmError.error?.details?.[0]?.errorCode || "UNKNOWN"
            });
          }
        }
        console.log({ event: "notify_finished", sent, failed, matchedDevices: uniqueDeviceTokens.length, recipientCount: recipients.length });
        return json({ ok: failed === 0, sent, failed, recipients: recipients.length });
      } catch (error) {
        console.error({ event: "notify_unhandled_error", errorName: error?.name || "Error" });
        return json({ error: "notification_send_failed" }, 500);
      }
    }

    if (url.pathname !== "/login" || request.method !== "POST") {
      return json({ error: "not_found" }, 404);
    }

    // Approximate per-IP throttling. The configured limit allows a small
    // group of employees to sign in around the same time.
    if (env.LOGIN_RATE_LIMITER) {
      const ip = request.headers.get("CF-Connecting-IP") || "unknown";
      const limit = await env.LOGIN_RATE_LIMITER.limit({ key: ip });
      if (!limit.success) return json({ error: "too_many_attempts" }, 429);
    }

    const length = Number(request.headers.get("content-length") || "0");
    if (length > 1024) return json({ error: "invalid_request" }, 413);

    let body;
    try {
      body = await request.json();
    } catch {
      return json({ error: "invalid_request" }, 400);
    }

    const code = typeof body?.code === "string" ? body.code.trim() : "";
    if (!/^\d{4,6}$/.test(code)) {
      return json({ error: "invalid_code" }, 401);
    }

    let accounts;
    let serviceAccount;
    try {
      accounts = JSON.parse(env.EMPLOYEE_CODES_JSON || "{}");
      serviceAccount = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON || "{}");
    } catch {
      return json({ error: "server_configuration_error" }, 500);
    }

    const account = accounts[code];
    if (
      !account ||
      typeof account.uid !== "string" ||
      !/^[a-zA-Z0-9_-]{1,128}$/.test(account.uid) ||
      typeof account.employeeName !== "string" ||
      !serviceAccount.client_email ||
      !serviceAccount.private_key ||
      !serviceAccount.project_id
    ) {
      return json({ error: account ? "server_configuration_error" : "invalid_code" }, account ? 500 : 401);
    }

    try {
      const customToken = await createFirebaseCustomToken(serviceAccount, account);
      return json({
        customToken,
        uid: account.uid,
        employeeName: account.employeeName,
        employeeCode: code
      });
    } catch {
      // Never log credentials, private keys, or submitted employee codes.
      return json({ error: "token_creation_failed" }, 500);
    }
  }
};
