<#import "footer.ftl" as loginFooter>
<#--
  ProctorLab's layout for every sign-in page Keycloak shows (sign in, create an account, reset or update a password, verify an
  email, errors...): the brand panel of the web app's own sign-in page on the left, the form on the right. The pages
  themselves come from Keycloak's "base" theme and are styled through theme.properties' class names and proctorlab.css.
-->
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html class="${properties.kcHtmlClass!}" lang="${lang}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <meta name="color-scheme" content="light dark">
    <script>
        // The person's light or dark choice from the app (?pl_theme= on the sign-in redirect), kept on this origin for the
        // pages that follow (sign-up, password reset, the email link), and applied before anything is drawn.
        (function () {
            var key = "proctorlab-theme";
            try {
                var asked = new URLSearchParams(location.search).get("pl_theme");
                if (asked === "light" || asked === "dark") localStorage.setItem(key, asked);
                else if (asked === "system") localStorage.removeItem(key);
                var chosen = localStorage.getItem(key);
                if (chosen === "light" || chosen === "dark") document.documentElement.setAttribute("data-theme", chosen);
            } catch (e) { /* no storage: the system's setting decides */ }
        })();
    </script>
    <meta name="robots" content="noindex, nofollow">
    <title>${title!msg("loginTitle")}</title>
    <link rel="icon" type="image/svg+xml" href="${url.resourcesPath}/img/favicon.svg">
    <link rel="preload" href="${url.resourcesPath}/fonts/ibm-plex-sans-latin-wght-normal.woff2" as="font" type="font/woff2" crossorigin>
    <#if properties.styles?has_content>
        <#list properties.styles?split(' ') as style>
            <link href="${url.resourcesPath}/${style}" rel="stylesheet">
        </#list>
    </#if>
    <script type="importmap">
        { "imports": { "rfc4648": "${url.resourcesCommonPath}/vendor/rfc4648/rfc4648.js" } }
    </script>
    <#if scripts??>
        <#list scripts as script>
            <script src="${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <script type="module">
        <#outputformat "JavaScript">
        import { startSessionPolling } from ${(url.resourcesPath + "/js/authChecker.js")?c};
        startSessionPolling(${url.ssoLoginInOtherTabsUrl?c});
        </#outputformat>
    </script>
    <script type="module">
        // Links that must be followed once (Keycloak's "data-once-link"), and the submit buttons that must not be pressed twice.
        document.addEventListener("click", (event) => {
            const link = event.target.closest("a[data-once-link]");
            if (!link) return;
            if (link.getAttribute("aria-disabled") === "true") { event.preventDefault(); return; }
            link.setAttribute("aria-disabled", "true");
        });
    </script>
    <#if authenticationSession??>
        <script type="module">
            <#outputformat "JavaScript">
            import { checkAuthSession } from ${(url.resourcesPath + "/js/authChecker.js")?c};
            checkAuthSession(${authenticationSession.authSessionIdHash?c});
            </#outputformat>
        </script>
    </#if>
</head>

<body class="${properties.kcBodyClass!} ${bodyClass}" data-page-id="login-${pageId}">
<div class="${properties.kcLoginClass!}">
    <#-- The logo leads back to the welcome page: the web client's Home URL in Keycloak (baseUrl in realm-export.json). -->
    <#assign home = (client.baseUrl)!"">
    <aside class="pl-brand">
        <#if home?has_content>
            <a class="pl-brand-home" href="${home}" aria-label="ProctorLab home"><img class="pl-brand-logo" src="${url.resourcesPath}/img/logo-on-dark.svg" alt=""></a>
        <#else>
            <img class="pl-brand-logo" src="${url.resourcesPath}/img/logo-on-dark.svg" alt="">
        </#if>
        <p class="pl-brand-claim">Coding exams in a real editor, watched as they happen.</p>
        <#-- The product itself: the candidate's exam (a real screenshot), tilted, with what happens around it. -->
        <figure class="pl-stage" aria-hidden="true">
            <div class="pl-stage-plane">
                <div class="pl-window">
                    <div class="pl-window-bar"><span></span><span></span><span></span><em>Candidate: the exam</em></div>
                    <img class="pl-only-light" src="${url.resourcesPath}/img/exam-light.webp" alt="" width="2160" height="1350" loading="lazy">
                    <img class="pl-only-dark" src="${url.resourcesPath}/img/exam-dark.webp" alt="" width="2160" height="1350" loading="lazy">
                </div>
                <div class="pl-chip pl-chip-timer"><span class="pl-chip-icon pl-icon pl-icon-clock"></span>01:24:09</div>
                <div class="pl-chip pl-chip-checkin"><span class="pl-chip-dot"></span><span><strong>Check-in approved</strong>Selfie, document and room</span></div>
                <div class="pl-chip pl-chip-score">
                    <img class="pl-only-light" src="${url.resourcesPath}/img/score-light.webp" alt="" width="1140" height="930" loading="lazy">
                    <img class="pl-only-dark" src="${url.resourcesPath}/img/score-dark.webp" alt="" width="1140" height="930" loading="lazy">
                </div>
            </div>
        </figure>
        <ul class="pl-brand-facts" aria-hidden="true">
            <li>Offline VS Code for each candidate</li>
            <li>Identity and room checked on the phone</li>
            <li>Graded by hidden tests, certified</li>
        </ul>
    </aside>

    <main class="pl-main">
        <div class="${properties.kcFormCardClass!}">
            <#if home?has_content>
                <a class="pl-card-home" href="${home}" aria-label="ProctorLab home"><img class="pl-card-logo" src="${url.resourcesPath}/img/logo.svg" alt=""></a>
            <#else>
                <img class="pl-card-logo" src="${url.resourcesPath}/img/logo.svg" alt="ProctorLab">
            </#if>
            <#-- Sign in and create an account are two sides of one door: a switch between them, on those two pages. -->
            <#if (pageId == "login.ftl" || pageId == "login" || pageId == "register.ftl" || pageId == "register") && realm.registrationAllowed>
                <#assign onRegister = pageId?starts_with("register")>
                <nav class="pl-switch" aria-label="Sign in or create an account">
                    <a href="${url.loginUrl}" <#if !onRegister>aria-current="page"</#if>>Sign in</a>
                    <a href="${url.registrationUrl}" <#if onRegister>aria-current="page"</#if>>Create an account</a>
                </nav>
            </#if>
            <header class="${properties.kcFormHeaderClass!}">
                <#if !(auth?has_content && auth.showUsername() && !auth.showResetCredentials())>
                    <h1 id="kc-page-title"><#nested "header"></h1>
                    <#if pageId == "register">
                        <p class="pl-lead">We will email you a link to confirm your address, then you choose your password.</p>
                    <#elseif pageId == "login.ftl" || pageId == "login">
                        <p class="pl-lead">Create exams, watch a session live, or take the exam you were invited to.</p>
                    </#if>
                <#else>
                    <#nested "show-username">
                    <div id="kc-username" class="pl-attempted">
                        <span id="kc-attempted-username">${auth.attemptedUsername}</span>
                        <a id="reset-login" href="${url.loginRestartFlowUrl}">${msg("restartLoginTooltip")}</a>
                    </div>
                </#if>
                <#if displayRequiredFields>
                    <p class="pl-required-note"><span class="required">*</span> ${msg("requiredFields")}</p>
                </#if>
            </header>

            <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
                <div class="${properties.kcAlertClass!} pl-alert-${message.type}" role="<#if message.type = 'error'>alert<#else>status</#if>">
                    <#if message.type = 'success'><span class="${properties.kcFeedbackSuccessIcon!}" aria-hidden="true"></span></#if>
                    <#if message.type = 'warning'><span class="${properties.kcFeedbackWarningIcon!}" aria-hidden="true"></span></#if>
                    <#if message.type = 'error'><span class="${properties.kcFeedbackErrorIcon!}" aria-hidden="true"></span></#if>
                    <#if message.type = 'info'><span class="${properties.kcFeedbackInfoIcon!}" aria-hidden="true"></span></#if>
                    <span class="${properties.kcAlertTitleClass!}">${kcSanitize(message.summary)?no_esc}</span>
                </div>
            </#if>

            <div id="kc-content">
                <#nested "form">

                <#if auth?has_content && auth.showTryAnotherWayLink()>
                    <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post">
                        <input type="hidden" name="tryAnotherWay" value="on"/>
                        <button type="submit" class="pl-link-button">${msg("doTryAnotherWay")}</button>
                    </form>
                </#if>

                <#nested "socialProviders">

                <#if displayInfo>
                    <div id="kc-info" class="${properties.kcSignUpClass!}">
                        <div id="kc-info-wrapper" class="${properties.kcInfoAreaWrapperClass!}">
                            <#nested "info">
                        </div>
                    </div>
                </#if>
            </div>
            <@loginFooter.content/>
        </div>
        <footer class="pl-legal">
            <p>Taking an exam? Sign in with the email your invitation was sent to.</p>
            <#if home?has_content>
                <nav aria-label="ProctorLab">
                    <a href="${home}">Home</a>
                    <a href="${home}pricing">Pricing</a>
                    <a href="${home}verify">Verify a certificate</a>
                </nav>
            </#if>
        </footer>
    </main>
</div>
</body>
</html>
</#macro>
