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
    <meta name="robots" content="noindex, nofollow">
    <title>${title!msg("loginTitle")}</title>
    <link rel="icon" type="image/svg+xml" href="${url.resourcesPath}/img/favicon.svg">
    <link rel="preload" href="${url.resourcesPath}/fonts/geist-latin-wght-normal.woff2" as="font" type="font/woff2" crossorigin>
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
    <aside class="pl-brand" aria-hidden="true">
        <img class="pl-brand-logo" src="${url.resourcesPath}/img/logo-on-dark.svg" alt="">
        <div class="pl-brand-body">
            <p class="pl-brand-claim">Proctored exams in real development environments.</p>
            <ul class="pl-brand-points">
                <li>
                    <span class="pl-brand-icon"><svg viewBox="0 0 24 24"><path d="m18 16 4-4-4-4"/><path d="m6 8-4 4 4 4"/><path d="m14.5 4-5 16"/></svg></span>
                    <span><strong>Real projects, not puzzles</strong>Each candidate codes in their own VS Code, built from your environment, with no internet.</span>
                </li>
                <li>
                    <span class="pl-brand-icon"><svg viewBox="0 0 24 24"><path d="M3 7V5a2 2 0 0 1 2-2h2"/><path d="M17 3h2a2 2 0 0 1 2 2v2"/><path d="M21 17v2a2 2 0 0 1-2 2h-2"/><path d="M7 21H5a2 2 0 0 1-2-2v-2"/><path d="M8 14s1.5 2 4 2 4-2 4-2"/><path d="M9 9h.01"/><path d="M15 9h.01"/></svg></span>
                    <span><strong>Identity, room and screen checked</strong>A live selfie and ID on the phone, then camera, screens and programs watched on the candidate's computer.</span>
                </li>
                <li>
                    <span class="pl-brand-icon"><svg viewBox="0 0 24 24"><path d="M3.85 8.62a4 4 0 0 1 4.78-4.77 4 4 0 0 1 6.74 0 4 4 0 0 1 4.78 4.78 4 4 0 0 1 0 6.74 4 4 0 0 1-4.77 4.78 4 4 0 0 1-6.75 0 4 4 0 0 1-4.78-4.77 4 4 0 0 1 0-6.76Z"/><path d="m9 12 2 2 4-4"/></svg></span>
                    <span><strong>Graded, then certified</strong>Hidden tests grade every submission; passing candidates get a certificate anyone can verify.</span>
                </li>
            </ul>
        </div>
        <p class="pl-brand-foot">For universities, hiring teams, certification centres and trainers.</p>
    </aside>

    <main class="pl-main">
        <div class="${properties.kcFormCardClass!}">
            <img class="pl-card-logo" src="${url.resourcesPath}/img/logo.svg" alt="ProctorLab">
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
        <p class="pl-legal">Taking an exam? Sign in with the email your invitation was sent to.</p>
    </main>
</div>
</body>
</html>
</#macro>
