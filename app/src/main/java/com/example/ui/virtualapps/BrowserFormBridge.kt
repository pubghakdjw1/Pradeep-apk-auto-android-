package com.example.ui.virtualapps

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import com.example.data.db.VirtualDeviceEntity
import com.example.model.FormFieldCategory
import org.json.JSONObject

class DroidSpaceFormJsBridge(
    private val onFormEventCallback: (
        fieldKey: String,
        selectorHint: String,
        category: FormFieldCategory,
        typedValue: String,
        isInputEvent: Boolean
    ) -> Unit,
    private val onWebCopyCallback: (copiedText: String) -> Unit = {},
    private val onChoiceEventCallback: (
        fieldKey: String,
        selectorHint: String,
        selectedValue: String,
        selectedIndex: Int,
        isChecked: Boolean,
        isCheckboxOrRadio: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    private val onFormSubmitCallback: (selectorHint: String) -> Unit = {},
    private val onProxyHttpRequest: (
        requestId: String,
        url: String,
        method: String,
        headersJson: String,
        bodyText: String
    ) -> Unit = { _, _, _, _, _ -> }
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun proxyHttpAsync(
        requestId: String?,
        url: String?,
        method: String?,
        headersJson: String?,
        bodyText: String?
    ) {
        val cleanId = requestId?.takeIf { it.isNotBlank() } ?: return
        val cleanUrl = url?.trim().orEmpty()
        val cleanMethod = method?.trim()?.uppercase()?.ifBlank { "POST" } ?: "POST"
        onProxyHttpRequest(
            cleanId,
            cleanUrl,
            cleanMethod,
            headersJson ?: "{}",
            bodyText ?: ""
        )
    }

    @JavascriptInterface
    fun onFormEvent(
        fieldKey: String?,
        selectorHint: String?,
        categoryName: String?,
        typedValue: String?,
        isInputEvent: Boolean
    ) {
        val cleanKey = fieldKey?.takeIf { it.isNotBlank() } ?: return
        val cleanSelector = selectorHint?.takeIf { it.isNotBlank() } ?: cleanKey
        val category = FormFieldCategory.fromKey(categoryName)
        val value = typedValue ?: ""
        mainHandler.post {
            onFormEventCallback(cleanKey, cleanSelector, category, value, isInputEvent)
        }
    }

    @JavascriptInterface
    fun onChoiceEvent(
        fieldKey: String?,
        selectorHint: String?,
        selectedValue: String?,
        selectedIndex: Int,
        isChecked: Boolean,
        isCheckboxOrRadio: Boolean
    ) {
        val cleanKey = fieldKey?.takeIf { it.isNotBlank() } ?: return
        val cleanSelector = selectorHint?.takeIf { it.isNotBlank() } ?: cleanKey
        mainHandler.post {
            onChoiceEventCallback(
                cleanKey,
                cleanSelector,
                selectedValue ?: "",
                selectedIndex,
                isChecked,
                isCheckboxOrRadio
            )
        }
    }

    @JavascriptInterface
    fun onFormSubmit(selectorHint: String?) {
        val cleanSelector = selectorHint?.trim().orEmpty()
        mainHandler.post {
            onFormSubmitCallback(cleanSelector)
        }
    }

    @JavascriptInterface
    fun onWebCopy(copiedText: String?) {
        val clean = copiedText?.trim()?.takeIf { it.isNotEmpty() } ?: return
        mainHandler.post {
            onWebCopyCallback(clean)
        }
    }
}

object BrowserFormScripts {

    fun buildFormObserverJs(): String = """
        (function() {
            if (window.__dsFormObserverInstalled) return;
            window.__dsFormObserverInstalled = true;

            const getDescriptor = (el) => {
                if (!el) return '';
                let labelText = '';
                try {
                    if (el.id) {
                        const lbl = document.querySelector('label[for="' + CSS.escape(el.id) + '"]');
                        if (lbl) labelText += ' ' + (lbl.innerText || lbl.textContent || '');
                    }
                    const parentLbl = el.closest && el.closest('label');
                    if (parentLbl) labelText += ' ' + (parentLbl.innerText || parentLbl.textContent || '');
                } catch(e) {}
                return [
                    el.getAttribute('autocomplete') || '',
                    el.name || '',
                    el.id || '',
                    el.placeholder || '',
                    el.getAttribute('aria-label') || '',
                    el.type || '',
                    labelText
                ].join(' ').toLowerCase();
            };

            const classifyField = (el) => {
                const type = (el.type || '').toLowerCase();
                const d = getDescriptor(el);
                if (type === 'password' || d.includes('password') || d.includes('passcode')) return 'PASSWORD';
                if (type === 'email' || d.includes('email') || d.includes('e-mail') || d.includes('gmail')) return 'EMAIL';
                if (type === 'tel' || d.includes('phone') || d.includes('mobile') || d.includes('whatsapp') || d.includes('contact')) return 'PHONE';
                if (d.includes('first name') || d.includes('fname') || d.includes('first_name') || d.includes('firstname') || d.includes('given-name') || d.includes('given name')) return 'FIRST_NAME';
                if (d.includes('last name') || d.includes('lname') || d.includes('last_name') || d.includes('lastname') || d.includes('surname') || d.includes('family-name')) return 'LAST_NAME';
                if (d.includes('username') || d.includes('user_name') || d.includes('userid') || d.includes('handle')) return 'USERNAME';
                if (d.includes('full name') || d.includes('fullname') || d.includes('your name') || d.includes('name')) return 'FULL_NAME';
                if (d.includes('pin') && !d.includes('password') || d.includes('zip') || d.includes('postal')) return 'PIN_CODE';
                if (d.includes('city') || d.includes('town')) return 'CITY';
                if (d.includes('state') || d.includes('province')) return 'STATE';
                if (d.includes('country') || d.includes('nation')) return 'COUNTRY';
                if (d.includes('address') || d.includes('street') || d.includes('locality') || d.includes('house')) return 'ADDRESS';
                if (type === 'date' || d.includes('dob') || d.includes('birth')) return 'DOB';
                if (d.includes('gender') || d.includes('sex')) return 'GENDER';
                if (d.includes('otp') || d.includes('verification') || d.includes('coupon') || d.includes('promo') || d.includes('captcha')) return 'OTP_OR_CODE';
                if (type === 'search' || d.includes('search') || d.includes('query')) return 'SEARCH_OR_URL';
                return 'GENERIC_TEXT';
            };

            const buildSelector = (el) => {
                if (!el || !el.tagName) return '';
                if (el.id) return '#' + CSS.escape(el.id);
                if (el.name) return el.tagName.toLowerCase() + '[name="' + String(el.name).replace(/"/g, '\\"') + '"]';
                if (el.getAttribute && el.getAttribute('data-testid')) {
                    return '[data-testid="' + String(el.getAttribute('data-testid')).replace(/"/g, '\\"') + '"]';
                }
                if (el.placeholder) return el.tagName.toLowerCase() + '[placeholder="' + String(el.placeholder).replace(/"/g, '\\"') + '"]';
                if (el.getAttribute && el.getAttribute('aria-label')) {
                    return el.tagName.toLowerCase() + '[aria-label="' + String(el.getAttribute('aria-label')).replace(/"/g, '\\"') + '"]';
                }
                if (el.tagName === 'A' && el.getAttribute('href')) {
                    const href = String(el.getAttribute('href'));
                    if (href.length > 0 && href.length <= 120 && !href.startsWith('javascript:')) {
                        return 'a[href="' + href.replace(/"/g, '\\"') + '"]';
                    }
                }
                const all = Array.from(document.querySelectorAll(el.tagName));
                const idx = all.indexOf(el);
                return el.tagName.toLowerCase() + ':nth-of-type(' + (idx + 1) + ')';
            };

            const buildDomPath = (el) => {
                const parts = [];
                let cur = el;
                while (cur && cur.nodeType === 1 && cur.tagName && parts.length < 10) {
                    const tag = cur.tagName.toLowerCase();
                    if (cur.id) {
                        parts.unshift('#' + CSS.escape(cur.id));
                        break;
                    }
                    if (tag === 'body' || tag === 'html') {
                        parts.unshift(tag);
                        break;
                    }
                    let nth = 1;
                    let sib = cur.previousElementSibling;
                    while (sib) {
                        nth++;
                        sib = sib.previousElementSibling;
                    }
                    parts.unshift(tag + ':nth-child(' + nth + ')');
                    cur = cur.parentElement;
                }
                return parts.join(' > ');
            };

            window.__dsClassifyField = classifyField;
            window.__dsBuildSelector = buildSelector;

            window.__dsGetSelectorAtPoint = (nx, ny) => {
                try {
                    const x = nx * window.innerWidth;
                    const y = ny * window.innerHeight;
                    let el = document.elementFromPoint(x, y);
                    if (!el) return '';
                    const clickable = el.closest ? el.closest('button, a, [role="button"], input, select, textarea, label, [data-clipboard-text]') : null;
                    if (clickable) el = clickable;
                    return buildSelector(el);
                } catch(e) {
                    return '';
                }
            };

            window.__dsGetTapTargetAtPoint = (nx, ny) => {
                try {
                    const x = nx * window.innerWidth;
                    const y = ny * window.innerHeight;
                    let el = document.elementFromPoint(x, y);
                    if (!el) return '{}';
                    const clickable = el.closest ? el.closest('button, a, [role="button"], input, select, textarea, label, [data-clipboard-text]') : null;
                    if (clickable) el = clickable;
                    const rawText = (el.innerText || el.textContent || el.value || (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title') || el.getAttribute('placeholder'))) || '').trim();
                    const cleanText = rawText.replace(/\s+/g, ' ').slice(0, 64);
                    return JSON.stringify({
                        selector: buildSelector(el),
                        domPath: buildDomPath(el),
                        text: cleanText,
                        tag: el.tagName ? el.tagName.toUpperCase() : ''
                    });
                } catch(e) {
                    return '{}';
                }
            };

            const emitCopy = (text) => {
                if (!text || !window.DroidSpaceBridge || !window.DroidSpaceBridge.onWebCopy) return;
                const clean = String(text).trim();
                if (clean.length > 0) {
                    window.__dsVirtualClip = clean;
                    window.DroidSpaceBridge.onWebCopy(clean);
                }
            };

            // Intercept Web Clipboard API & execCommand('copy') + copy event (works even on background headless WebViews!)
            if (!window.__dsClipboardInstalled) {
                window.__dsClipboardInstalled = true;
                try {
                    document.hasFocus = () => true;
                } catch(e) {}
                try {
                    if (!navigator.clipboard) {
                        Object.defineProperty(navigator, 'clipboard', {
                            value: {
                                writeText: (t) => { emitCopy(t); return Promise.resolve(); },
                                readText: () => Promise.resolve(window.__dsVirtualClip || '')
                            },
                            configurable: true
                        });
                    } else {
                        const origWriteText = navigator.clipboard.writeText ? navigator.clipboard.writeText.bind(navigator.clipboard) : null;
                        navigator.clipboard.writeText = (t) => {
                            emitCopy(t);
                            if (origWriteText) {
                                return origWriteText(t).catch(() => Promise.resolve());
                            }
                            return Promise.resolve();
                        };
                        if (navigator.clipboard.readText) {
                            const origReadText = navigator.clipboard.readText.bind(navigator.clipboard);
                            navigator.clipboard.readText = () => {
                                if (window.__dsVirtualClip) return Promise.resolve(window.__dsVirtualClip);
                                return origReadText().catch(() => '');
                            };
                        }
                    }
                } catch(e) {}

                try {
                    const origExec = document.execCommand ? document.execCommand.bind(document) : null;
                    if (origExec) {
                        document.execCommand = function(cmd, showUI, val) {
                            const res = origExec(cmd, showUI, val);
                            if (String(cmd).toLowerCase() === 'copy') {
                                setTimeout(() => {
                                    const sel = window.getSelection ? String(window.getSelection().toString() || '').trim() : '';
                                    const activeVal = (document.activeElement && document.activeElement.value) ? String(document.activeElement.value).trim() : '';
                                    emitCopy(sel || activeVal);
                                }, 15);
                            }
                            return res;
                        };
                    }
                } catch(e) {}

                document.addEventListener('copy', (e) => {
                    try {
                        let txt = '';
                        if (e.clipboardData && e.clipboardData.getData) {
                            txt = e.clipboardData.getData('text/plain') || '';
                        }
                        if (!txt && window.getSelection) {
                            txt = window.getSelection().toString() || '';
                        }
                        if (!txt && document.activeElement && document.activeElement.value) {
                            txt = document.activeElement.value;
                        }
                        emitCopy(txt);
                    } catch(err) {}
                }, true);

                // Capture clicks on data-clipboard-text or text/icon Copy buttons
                document.addEventListener('click', (e) => {
                    try {
                        const btn = e.target && e.target.closest ? e.target.closest('[data-clipboard-text], [data-copy], button, a, [role="button"]') : e.target;
                        if (!btn) return;
                        const attrClip = btn.getAttribute && (btn.getAttribute('data-clipboard-text') || btn.getAttribute('data-copy'));
                        if (attrClip) {
                            emitCopy(attrClip);
                            return;
                        }
                        const meta = [
                            btn.innerText || btn.textContent || '',
                            (btn.getAttribute && btn.getAttribute('aria-label')) || '',
                            (btn.getAttribute && btn.getAttribute('title')) || '',
                            btn.id || '',
                            typeof btn.className === 'string' ? btn.className : ''
                        ].join(' ').toLowerCase();
                        if (meta.includes('copy')) {
                            setTimeout(() => {
                                if (window.__dsCopyCurrentContext) window.__dsCopyCurrentContext(true);
                            }, 90);
                        }
                    } catch(err) {}
                }, true);
            }

            window.__dsCopyCurrentContext = (preferMailOrOtp) => {
                try {
                    const sel = window.getSelection ? String(window.getSelection().toString() || '').trim() : '';
                    if (sel) { emitCopy(sel); return; }
                    if (!preferMailOrOtp) {
                        const active = document.activeElement || window.__dsLastFocusedEl;
                        if (active && active.value && String(active.value).trim()) {
                            emitCopy(String(active.value).trim());
                            return;
                        }
                    }
                    const emailInp = document.querySelector('input#mail, input#fe_text, input[type="email"], input[readonly][value*="@"], input[value*="@"]');
                    if (emailInp && emailInp.value && emailInp.value.includes('@')) {
                        emitCopy(emailInp.value);
                        return;
                    }
                    const emailTextEl = document.querySelector('#mailAddress, .mail-address, [data-clipboard-text*="@"]');
                    if (emailTextEl) {
                        const val = emailTextEl.value || emailTextEl.getAttribute('data-clipboard-text') || emailTextEl.innerText || '';
                        if (val.includes('@')) { emitCopy(val.trim()); return; }
                    }
                    const bodyText = document.body ? (document.body.innerText || '') : '';
                    const emailMatch = bodyText.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/);
                    if (emailMatch && emailMatch[0]) {
                        emitCopy(emailMatch[0]);
                        return;
                    }
                    const otpMatch = bodyText.match(/\b\d{4,8}\b/);
                    if (otpMatch && otpMatch[0]) {
                        emitCopy(otpMatch[0]);
                    }
                } catch(e) {}
            };

            window.__dsExtractOtpCode = () => {
                try {
                    const otpInp = document.querySelector('input[autocomplete="one-time-code"], input[name*="otp" i], input[id*="otp" i], input[name*="code" i], input[placeholder*="code" i], input[placeholder*="otp" i]');
                    const bodyText = document.body ? (document.body.innerText || '') : '';
                    const contextual = bodyText.match(/(?:otp|code|verification|verify|pin|passcode)[^0-9]{0,24}(\d{4,8})\b/i);
                    if (contextual && contextual[1]) return contextual[1];
                    const strictSix = bodyText.match(/\b(\d{6})\b/);
                    if (strictSix && strictSix[1]) return strictSix[1];
                    const anyOtp = bodyText.match(/\b(\d{4,8})\b/);
                    if (anyOtp && anyOtp[1]) return anyOtp[1];
                    if (otpInp && otpInp.value && /^\d{4,8}$/.test(otpInp.value.trim())) return otpInp.value.trim();
                } catch(e) {}
                return '';
            };

            window.__dsExtractOtpAndCopy = () => {
                const code = window.__dsExtractOtpCode ? window.__dsExtractOtpCode() : '';
                if (code) {
                    emitCopy(code);
                    return code;
                }
                return '';
            };

            let debounceTimer = null;
            const notify = (el, isInput) => {
                try {
                    if (!el || !window.DroidSpaceBridge || !window.DroidSpaceBridge.onFormEvent) return;
                    const tag = (el.tagName || '').toUpperCase();
                    if (tag !== 'INPUT' && tag !== 'TEXTAREA' && tag !== 'SELECT') return;
                    const type = (el.type || '').toLowerCase();
                    if (['hidden', 'submit', 'button', 'reset', 'file'].includes(type)) return;
                    window.__dsLastFocusedEl = el;
                    if (tag === 'SELECT' || type === 'checkbox' || type === 'radio') return;
                    const selector = buildSelector(el);
                    const cat = classifyField(el);
                    const key = cat + '::' + selector;
                    const val = (el.value !== undefined && el.value !== null) ? String(el.value) : '';
                    window.DroidSpaceBridge.onFormEvent(key, selector, cat, val, isInput);
                } catch(e) {}
            };

            document.addEventListener('focusin', (e) => {
                notify(e.target, false);
            }, true);

            document.addEventListener('input', (e) => {
                if (window.__dsSuppressInputEcho) return;
                const target = e.target;
                clearTimeout(debounceTimer);
                debounceTimer = setTimeout(() => notify(target, true), 90);
            }, true);

            document.addEventListener('change', (e) => {
                try {
                    if (window.__dsSuppressInputEcho) return;
                    const el = e.target;
                    if (!el || !window.DroidSpaceBridge || !window.DroidSpaceBridge.onChoiceEvent) return;
                    const tag = (el.tagName || '').toUpperCase();
                    const type = (el.type || '').toLowerCase();
                    if (tag === 'SELECT' || type === 'checkbox' || type === 'radio') {
                        const selector = buildSelector(el);
                        const cat = classifyField(el);
                        const key = cat + '::' + selector;
                        const isBox = (type === 'checkbox' || type === 'radio');
                        const selIdx = (tag === 'SELECT' && typeof el.selectedIndex === 'number') ? el.selectedIndex : -1;
                        const val = (el.value !== undefined && el.value !== null) ? String(el.value) : '';
                        window.DroidSpaceBridge.onChoiceEvent(key, selector, val, selIdx, !!el.checked, isBox);
                    }
                } catch(err) {}
            }, true);

            document.addEventListener('keydown', (e) => {
                try {
                    if (window.__dsSuppressInputEcho) return;
                    if (e.key === 'Enter' && window.DroidSpaceBridge && window.DroidSpaceBridge.onFormSubmit) {
                        const el = e.target;
                        const tag = el && el.tagName ? el.tagName.toUpperCase() : '';
                        if (tag === 'INPUT') {
                            const selector = buildSelector(el);
                            window.DroidSpaceBridge.onFormSubmit(selector);
                        }
                    }
                } catch(err) {}
            }, true);

            document.addEventListener('submit', (e) => {
                try {
                    if (window.__dsSuppressInputEcho) return;
                    if (window.DroidSpaceBridge && window.DroidSpaceBridge.onFormSubmit) {
                        const form = e.target;
                        const selector = form ? buildSelector(form) : '';
                        window.DroidSpaceBridge.onFormSubmit(selector);
                    }
                } catch(err) {}
            }, true);
        })();
    """.trimIndent()

    fun buildSmartTapJs(
        normX: Float,
        normY: Float,
        selectorHint: String,
        domPath: String = "",
        targetText: String = "",
        targetTag: String = ""
    ): String {
        val safeSelector = JSONObject.quote(selectorHint)
        val safeDomPath = JSONObject.quote(domPath)
        val safeText = JSONObject.quote(targetText)
        val safeTag = JSONObject.quote(targetTag)
        return """
            (function() {
                try {
                    let el = null;
                    const hint = $safeSelector;
                    const path = $safeDomPath;
                    const targetText = $safeText;
                    const targetTag = $safeTag;
                    const tx = $normX * window.innerWidth;
                    const ty = $normY * window.innerHeight;

                    // 1. Specific unique selector (id, name, data-testid, aria-label, href)
                    if (hint && !hint.includes(':nth-of-type')) {
                        try { el = document.querySelector(hint); } catch(e) {}
                    }

                    // 2. Full ancestor DOM path (:nth-child chain from #id/body)
                    if (!el && path) {
                        try {
                            const cand = document.querySelector(path);
                            if (cand && (!targetTag || cand.tagName.toUpperCase() === targetTag)) {
                                el = cand;
                            }
                        } catch(e) {}
                    }

                    // 3. Text + nearest-coordinate match for dynamic React/SPA buttons
                    if (!el && targetText && targetText.length >= 2) {
                        const candidates = Array.from(document.querySelectorAll('button, a, [role="button"], input[type="submit"], input[type="button"], label, span, div'));
                        let bestDist = 1e9;
                        const normTarget = targetText.toLowerCase();
                        for (const c of candidates) {
                            if (targetTag && c.tagName.toUpperCase() !== targetTag) continue;
                            const txt = (c.innerText || c.textContent || c.value || (c.getAttribute && (c.getAttribute('aria-label') || c.getAttribute('title'))) || '').replace(/\s+/g, ' ').trim().toLowerCase();
                            if (!txt || txt.length > 90) continue;
                            if (txt === normTarget || (normTarget.length >= 4 && txt.includes(normTarget))) {
                                const r = c.getBoundingClientRect();
                                if (r.width <= 0 || r.height <= 0) continue;
                                const cx = r.left + r.width / 2;
                                const cy = r.top + r.height / 2;
                                const dist = Math.hypot(cx - tx, cy - ty);
                                if (dist < bestDist) {
                                    bestDist = dist;
                                    el = c;
                                }
                            }
                        }
                    }

                    // 4. Exact point coordinate fallback (now matches 1:1 with synced viewport size)
                    if (!el) {
                        el = document.elementFromPoint(tx, ty);
                    }

                    if (el) {
                        try { el.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } catch(e) {}
                        const rect = el.getBoundingClientRect();
                        const cx = rect.width > 0 ? (rect.left + rect.width / 2) : tx;
                        const cy = rect.height > 0 ? (rect.top + rect.height / 2) : ty;
                        const evtOpts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                        try { el.dispatchEvent(new PointerEvent('pointerdown', evtOpts)); } catch(e) {}
                        try { el.dispatchEvent(new MouseEvent('mousedown', evtOpts)); } catch(e) {}
                        try { el.dispatchEvent(new PointerEvent('pointerup', evtOpts)); } catch(e) {}
                        try { el.dispatchEvent(new MouseEvent('mouseup', evtOpts)); } catch(e) {}
                        if (el.focus) el.focus();
                        if (el.click) el.click();
                        try {
                            const prev = el.style.outline;
                            el.style.outline = '2px solid #22D3EE';
                            setTimeout(() => { el.style.outline = prev; }, 350);
                        } catch(e) {}
                    }
                } catch(e) {}
            })();
        """.trimIndent()
    }

    fun buildApplySyncedInputJs(
        selectorHint: String,
        category: FormFieldCategory,
        valueToApply: String,
        highlightHex: String = "#22D3EE"
    ): String {
        val safeSelector = JSONObject.quote(selectorHint)
        val safeCategory = JSONObject.quote(category.name)
        val safeValue = JSONObject.quote(valueToApply)
        val safeColor = JSONObject.quote(highlightHex)

        return """
            (function() {
                try {
                    window.__dsSuppressInputEcho = true;
                    const setNativeVal = (el, val) => {
                        const proto = el.tagName === 'TEXTAREA'
                            ? window.HTMLTextAreaElement.prototype
                            : (el.tagName === 'SELECT' ? window.HTMLSelectElement.prototype : window.HTMLInputElement.prototype);
                        const desc = proto ? Object.getOwnPropertyDescriptor(proto, 'value') : null;
                        if (desc && desc.set) {
                            desc.set.call(el, val);
                        } else {
                            el.value = val;
                        }
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        try {
                            const prevBorder = el.style.outline;
                            el.style.outline = '2px solid ' + $safeColor;
                            setTimeout(() => { el.style.outline = prevBorder; }, 750);
                        } catch(e) {}
                    };

                    let el = null;
                    const sel = $safeSelector;
                    if (sel) {
                        try { el = document.querySelector(sel); } catch(e) {}
                    }
                    if (!el && window.__dsLastFocusedEl && window.__dsLastFocusedEl.isConnected) {
                        el = window.__dsLastFocusedEl;
                    }
                    if (!el && document.activeElement && ['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement.tagName)) {
                        el = document.activeElement;
                    }
                    if (!el && window.__dsClassifyField) {
                        const candidates = document.querySelectorAll('input, textarea, select');
                        for (const c of candidates) {
                            if (window.__dsClassifyField(c) === $safeCategory) {
                                el = c;
                                break;
                            }
                        }
                    }
                    if (!el) {
                        el = document.querySelector('input:not([type="hidden"]):not([type="submit"]):not([type="button"]):not([type="checkbox"]):not([type="radio"]), textarea');
                    }
                    if (el) {
                        if (el.focus) el.focus();
                        setNativeVal(el, $safeValue);
                    }
                } finally {
                    setTimeout(() => { window.__dsSuppressInputEcho = false; }, 120);
                }
            })();
        """.trimIndent()
    }

    fun buildSmartAutoFillJs(vm: VirtualDeviceEntity): String {
        val personaJson = JSONObject().apply {
            put("FIRST_NAME", vm.personaFirstName)
            put("LAST_NAME", vm.personaLastName)
            put("FULL_NAME", vm.personaFullName)
            put("USERNAME", vm.personaUsername)
            put("EMAIL", vm.personaEmail)
            put("PHONE", vm.personaPhone)
            put("ADDRESS", vm.personaAddress)
            put("CITY", vm.personaCity)
            put("STATE", vm.personaState)
            put("PIN_CODE", vm.personaPinCode)
            put("COUNTRY", vm.personaCountry)
            put("DOB", vm.personaDob)
            put("GENDER", vm.personaGender)
            put("PASSWORD", vm.personaPassword)
        }.toString()

        val vmSeed = (vm.id.coerceAtLeast(1L) % 100L).toInt()

        return """
            (function() {
                try {
                    window.__dsSuppressInputEcho = true;
                    const persona = $personaJson;
                    const vmSeed = $vmSeed;

                    const getDescriptor = (el) => {
                        let labelText = '';
                        try {
                            if (el.id) {
                                const lbl = document.querySelector('label[for="' + CSS.escape(el.id) + '"]');
                                if (lbl) labelText += ' ' + (lbl.innerText || lbl.textContent || '');
                            }
                            const parentLbl = el.closest && el.closest('label');
                            if (parentLbl) labelText += ' ' + (parentLbl.innerText || parentLbl.textContent || '');
                        } catch(e) {}
                        return [
                            el.getAttribute('autocomplete') || '',
                            el.name || '',
                            el.id || '',
                            el.placeholder || '',
                            el.getAttribute('aria-label') || '',
                            el.type || '',
                            labelText
                        ].join(' ').toLowerCase();
                    };

                    const classify = window.__dsClassifyField || function(el) {
                        const type = (el.type || '').toLowerCase();
                        const d = getDescriptor(el);
                        if (type === 'password' || d.includes('password') || d.includes('passcode')) return 'PASSWORD';
                        if (type === 'email' || d.includes('email') || d.includes('e-mail') || d.includes('gmail')) return 'EMAIL';
                        if (type === 'tel' || d.includes('phone') || d.includes('mobile') || d.includes('contact')) return 'PHONE';
                        if (d.includes('first name') || d.includes('fname') || d.includes('first_name') || d.includes('firstname')) return 'FIRST_NAME';
                        if (d.includes('last name') || d.includes('lname') || d.includes('last_name') || d.includes('lastname') || d.includes('surname')) return 'LAST_NAME';
                        if (d.includes('username') || d.includes('user_name') || d.includes('userid')) return 'USERNAME';
                        if (d.includes('name')) return 'FULL_NAME';
                        if ((d.includes('pin') && !d.includes('password')) || d.includes('zip') || d.includes('postal')) return 'PIN_CODE';
                        if (d.includes('city') || d.includes('town')) return 'CITY';
                        if (d.includes('state') || d.includes('province')) return 'STATE';
                        if (d.includes('country') || d.includes('nation')) return 'COUNTRY';
                        if (d.includes('address') || d.includes('street') || d.includes('locality')) return 'ADDRESS';
                        if (type === 'date' || d.includes('dob') || d.includes('birth')) return 'DOB';
                        if (d.includes('gender') || d.includes('sex')) return 'GENDER';
                        return 'GENERIC_TEXT';
                    };

                    const setNativeVal = (el, val) => {
                        const proto = el.tagName === 'TEXTAREA'
                            ? window.HTMLTextAreaElement.prototype
                            : (el.tagName === 'SELECT' ? window.HTMLSelectElement.prototype : window.HTMLInputElement.prototype);
                        const desc = proto ? Object.getOwnPropertyDescriptor(proto, 'value') : null;
                        if (desc && desc.set) {
                            desc.set.call(el, val);
                        } else {
                            el.value = val;
                        }
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        try {
                            el.style.outline = '2px solid #34D399';
                            setTimeout(() => { el.style.outline = ''; }, 900);
                        } catch(e) {}
                    };

                    const isVisible = (el) => {
                        const style = window.getComputedStyle(el);
                        return style.display !== 'none' && style.visibility !== 'hidden' && !el.disabled;
                    };

                    // 1. Fill text, email, tel, password, date, number, textarea inputs
                    const inputs = Array.from(document.querySelectorAll('input, textarea'));
                    const radioGroups = {};
                    inputs.forEach((el, idx) => {
                        if (!isVisible(el)) return;
                        const type = (el.type || 'text').toLowerCase();
                        if (['hidden', 'submit', 'button', 'reset', 'image', 'file'].includes(type)) return;

                        if (type === 'radio') {
                            const group = el.name || ('radio_' + idx);
                            if (!radioGroups[group]) radioGroups[group] = [];
                            radioGroups[group].push(el);
                            return;
                        }

                        if (type === 'checkbox') {
                            if (!el.checked) {
                                el.checked = true;
                                el.dispatchEvent(new Event('change', { bubbles: true }));
                                el.dispatchEvent(new Event('click', { bubbles: true }));
                            }
                            return;
                        }

                        const cat = classify(el);
                        if (cat === 'SEARCH_OR_URL' || cat === 'OTP_OR_CODE') return;
                        let val = persona[cat];
                        if (!val) {
                            if (type === 'number') {
                                val = String(20 + (vmSeed % 40));
                            } else {
                                val = persona.FULL_NAME + ' #' + (vmSeed + 10);
                            }
                        }
                        setNativeVal(el, val);
                    });

                    // 2. Smart Radio Selection (gender match or persona-distributed pick)
                    Object.keys(radioGroups).forEach((groupName) => {
                        const radios = radioGroups[groupName];
                        if (!radios || radios.length === 0) return;
                        let chosen = null;
                        const targetGender = persona.GENDER.toLowerCase();
                        for (const r of radios) {
                            const d = getDescriptor(r) + ' ' + (r.value || '').toLowerCase();
                            if (d.includes(targetGender)) {
                                chosen = r;
                                break;
                            }
                        }
                        if (!chosen) {
                            chosen = radios[vmSeed % radios.length];
                        }
                        if (chosen) {
                            chosen.checked = true;
                            chosen.dispatchEvent(new Event('change', { bubbles: true }));
                            chosen.dispatchEvent(new Event('click', { bubbles: true }));
                        }
                    });

                    // 3. Smart <select> Dropdown Auto-Select
                    const selects = Array.from(document.querySelectorAll('select'));
                    selects.forEach((sel) => {
                        if (!isVisible(sel) || !sel.options || sel.options.length === 0) return;
                        const cat = classify(sel);
                        const desired = (persona[cat] || '').toLowerCase();
                        const validOpts = Array.from(sel.options).filter((o, i) => {
                            if (o.disabled) return false;
                            const txt = (o.text || '').trim().toLowerCase();
                            const val = (o.value || '').trim().toLowerCase();
                            if (i === 0 && (val === '' || txt.startsWith('select') || txt.startsWith('choose') || txt.startsWith('--'))) {
                                return false;
                            }
                            return true;
                        });
                        if (validOpts.length === 0) return;

                        let match = null;
                        if (desired) {
                            match = validOpts.find((o) =>
                                (o.text || '').toLowerCase().includes(desired) ||
                                (o.value || '').toLowerCase().includes(desired)
                            );
                        }
                        if (!match) {
                            match = validOpts[vmSeed % validOpts.length];
                        }
                        if (match) {
                            setNativeVal(sel, match.value);
                        }
                    });
                } finally {
                    setTimeout(() => { window.__dsSuppressInputEcho = false; }, 150);
                }
            })();
        """.trimIndent()
    }

    fun buildApplyChoiceJs(
        selectorHint: String,
        selectedValue: String,
        selectedIndex: Int,
        isChecked: Boolean,
        isCheckboxOrRadio: Boolean
    ): String {
        val safeSelector = JSONObject.quote(selectorHint)
        val safeVal = JSONObject.quote(selectedValue)
        return """
            (function() {
                try {
                    window.__dsSuppressInputEcho = true;
                    let el = null;
                    const sel = $safeSelector;
                    if (sel) {
                        try { el = document.querySelector(sel); } catch(e) {}
                    }
                    if (!el && $isCheckboxOrRadio) {
                        const val = $safeVal;
                        el = document.querySelector('input[type="checkbox"][value="' + val + '"], input[type="radio"][value="' + val + '"]');
                    }
                    if (!el) return;
                    if ($isCheckboxOrRadio) {
                        el.checked = $isChecked;
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        el.dispatchEvent(new Event('click', { bubbles: true }));
                    } else if (el.tagName === 'SELECT') {
                        const targetVal = $safeVal;
                        let matched = false;
                        if (targetVal) {
                            for (const opt of el.options) {
                                if (opt.value === targetVal) {
                                    el.value = targetVal;
                                    matched = true;
                                    break;
                                }
                            }
                        }
                        if (!matched && $selectedIndex >= 0 && $selectedIndex < el.options.length) {
                            el.selectedIndex = $selectedIndex;
                        }
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                    try {
                        const prev = el.style.outline;
                        el.style.outline = '2px solid #22D3EE';
                        setTimeout(() => { el.style.outline = prev; }, 650);
                    } catch(e) {}
                } finally {
                    setTimeout(() => { window.__dsSuppressInputEcho = false; }, 140);
                }
            })();
        """.trimIndent()
    }

    fun buildFormSubmitJs(selectorHint: String): String {
        val safeSelector = JSONObject.quote(selectorHint)
        return """
            (function() {
                try {
                    window.__dsSuppressInputEcho = true;
                    let target = null;
                    const sel = $safeSelector;
                    if (sel) {
                        try { target = document.querySelector(sel); } catch(e) {}
                    }
                    if (!target) {
                        target = window.__dsLastFocusedEl || document.activeElement;
                    }
                    const form = (target && target.tagName === 'FORM') ? target : (target && target.form ? target.form : document.querySelector('form'));
                    if (target && target.tagName === 'INPUT') {
                        const kd = new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
                        target.dispatchEvent(kd);
                    }
                    if (form) {
                        const submitBtn = form.querySelector('button[type="submit"], input[type="submit"], button:not([type="button"])');
                        if (submitBtn) {
                            submitBtn.click();
                        } else if (form.requestSubmit) {
                            form.requestSubmit();
                        } else {
                            form.submit();
                        }
                    }
                } catch(e) {} finally {
                    setTimeout(() => { window.__dsSuppressInputEcho = false; }, 180);
                }
            })();
        """.trimIndent()
    }

    fun buildAutoAcceptCookiesJs(): String = """
        (function() {
            try {
                const curHref = String(window.location && window.location.href ? window.location.href : '');
                if (!curHref || curHref === 'about:blank') return;
                if (window.__dsCookieAcceptedUrl === curHref) return;

                if (window.__dsCookieNavUrl !== curHref) {
                    window.__dsCookieNavUrl = curHref;
                    window.__dsCookieAutoAttempts = 0;
                    window.__dsCookieWatchUntil = Date.now() + 14000;
                }

                const CMP_SELECTORS = [
                    '#onetrust-accept-btn-handler',
                    '#CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll',
                    '#CybotCookiebotDialogBodyButtonAccept',
                    '#CybotCookiebotDialogBodyLevelButtonAccept',
                    '#didomi-notice-agree-button',
                    '.qc-cmp2-summary-buttons button[mode="primary"]',
                    '.qc-cmp2-footer button[mode="primary"]',
                    '.fc-cta-consent',
                    '.fc-button.fc-cta-consent',
                    'button[data-testid="uc-accept-all-button"]',
                    '[data-testid="uc-accept-all-button"]',
                    '#truste-consent-button',
                    '.truste_popframe a.call',
                    '.cky-btn-accept',
                    '[data-cky-tag="accept-button"]',
                    '.cmplz-accept',
                    '.iubenda-cs-accept-btn',
                    '#BorlabsCookieBoxBtnAll',
                    '._brlbs-btn-accept-all',
                    '.cm-btn-accept-all',
                    '[data-tid="banner-accept"]',
                    '#cn-accept-cookie',
                    '#wt-cli-accept-all-btn',
                    '#accept-recommended-btn-handler',
                    '#cookieChoiceDismiss',
                    '.osano-cm-accept-all',
                    '.cc-accept-all',
                    '.cc-btn.cc-allow',
                    '[data-cookiebanner="accept_button"]',
                    '[data-testid="cookie-policy-manage-dialog-accept-button"]',
                    '[data-testid="cookie-policy-banner-accept"]',
                    'form[action*="consent.google.com"] button[type="submit"]:last-of-type',
                    'form[action*="consent.youtube.com"] button[type="submit"]:last-of-type'
                ];

                const BLOCKED_WORDS = /\b(reject|decline|deny|disagree|refuse|manage|settings|customize|customise|options|preferences|necessary only|essential only|only essential|only necessary|more options|learn more|privacy policy|cookie policy|sign in|log in|login|register|create account|forgot)\b/i;
                const ACCEPT_EXACT = /^(accept all|accept all cookies|allow all|allow all cookies|agree all|agree to all|i agree|agree & continue|agree and continue|accept & continue|accept and continue|accept & close|accept cookies|allow cookies|yes, i agree|accept|agree|got it|ok, got it|okay, got it|i accept|accept & proceed|agree & proceed|enable all|allow everything|tout accepter|accepter tout|alle akzeptieren|alles akzeptieren|aceptar todo|aceptar todas|accetta tutto|aceitar tudo|स्वीकार करें|सभी स्वीकार करें)$/i;
                const CONTAINER_GUARD = /(cookie|consent|gdpr|privacy|tracking|onetrust|cookiebot|didomi|quantcast|usercentrics|complianz|iubenda|borlabs|osano|trustarc|fc-consent)/i;

                const isVisible = (el) => {
                    if (!el || !el.getBoundingClientRect) return false;
                    try {
                        const style = window.getComputedStyle(el);
                        if (!style || style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity || '1') <= 0.02) return false;
                        if (el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
                        const r = el.getBoundingClientRect();
                        return r.width >= 16 && r.height >= 14;
                    } catch(e) {
                        return false;
                    }
                };

                const triggerClick = (el) => {
                    if (!el || el.__dsCookieClicked) return false;
                    el.__dsCookieClicked = true;
                    try {
                        el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window }));
                        el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window }));
                    } catch(e) {}
                    try { el.click(); } catch(e) {}
                    window.__dsCookieAcceptedUrl = curHref;
                    return true;
                };

                const collectRoots = (rootDoc) => {
                    const roots = [];
                    if (!rootDoc) return roots;
                    roots.push(rootDoc);
                    try {
                        const all = rootDoc.querySelectorAll('*');
                        for (let i = 0; i < all.length && roots.length < 24; i++) {
                            if (all[i].shadowRoot) roots.push(all[i].shadowRoot);
                        }
                    } catch(e) {}
                    return roots;
                };

                const scanRoot = (root) => {
                    for (let i = 0; i < CMP_SELECTORS.length; i++) {
                        try {
                            const cand = root.querySelector(CMP_SELECTORS[i]);
                            if (cand && isVisible(cand)) {
                                if (triggerClick(cand)) return true;
                            }
                        } catch(e) {}
                    }

                    // Strict attribute match on buttons inside page
                    try {
                        const explicitBtns = root.querySelectorAll('button, [role="button"], input[type="button"], input[type="submit"], a[role="button"], a[id*="cookie" i], a[class*="cookie" i]');
                        for (const btn of explicitBtns) {
                            if (!isVisible(btn)) continue;
                            const meta = [
                                btn.id || '',
                                btn.getAttribute && btn.getAttribute('data-testid') || '',
                                btn.getAttribute && btn.getAttribute('aria-label') || '',
                                typeof btn.className === 'string' ? btn.className : ''
                            ].join(' ').toLowerCase();
                            const text = (btn.innerText || btn.textContent || btn.value || '').replace(/\s+/g, ' ').trim();
                            if (BLOCKED_WORDS.test(meta) || BLOCKED_WORDS.test(text)) continue;
                            if (/accept[_-]?all|allow[_-]?all|cookie[_-]?accept|agree[_-]?all/i.test(meta) && text.length <= 42) {
                                if (triggerClick(btn)) return true;
                            }
                        }
                    } catch(e) {}

                    // Container-scoped heuristic fallback (only inside genuine cookie/consent banners/dialogs)
                    try {
                        const containers = root.querySelectorAll(
                            '[role="dialog"], [aria-modal="true"], [id*="cookie" i], [class*="cookie" i], [id*="consent" i], [class*="consent" i], [id*="gdpr" i], [class*="gdpr" i], [class*="privacy" i], [class*="cmp" i]'
                        );
                        for (const box of containers) {
                            if (!box || box.tagName === 'BODY' || box.tagName === 'HTML' || !isVisible(box)) continue;
                            const boxMeta = [
                                box.id || '',
                                typeof box.className === 'string' ? box.className : '',
                                box.getAttribute && box.getAttribute('aria-label') || ''
                            ].join(' ');
                            const boxText = (box.innerText || box.textContent || '').slice(0, 800);
                            if (!CONTAINER_GUARD.test(boxMeta) && !CONTAINER_GUARD.test(boxText)) continue;
                            const btns = box.querySelectorAll('button, [role="button"], input[type="button"], input[type="submit"], a');
                            for (const btn of btns) {
                                if (!isVisible(btn)) continue;
                                const rawLabel = (btn.innerText || btn.textContent || btn.value || (btn.getAttribute && btn.getAttribute('aria-label')) || '').replace(/\s+/g, ' ').trim();
                                if (!rawLabel || rawLabel.length > 40) continue;
                                if (BLOCKED_WORDS.test(rawLabel)) continue;
                                if (ACCEPT_EXACT.test(rawLabel)) {
                                    if (triggerClick(btn)) return true;
                                }
                            }
                        }
                    } catch(e) {}

                    return false;
                };

                const runSweep = () => {
                    if (window.__dsCookieAcceptedUrl === curHref) return true;
                    if (Date.now() > (window.__dsCookieWatchUntil || 0)) return true;
                    window.__dsCookieAutoAttempts = (window.__dsCookieAutoAttempts || 0) + 1;
                    const roots = collectRoots(document);
                    for (const r of roots) {
                        if (scanRoot(r)) return true;
                    }
                    try {
                        const frames = document.querySelectorAll('iframe');
                        for (let i = 0; i < frames.length && i < 6; i++) {
                            try {
                                const fDoc = frames[i].contentDocument;
                                if (fDoc) {
                                    const fRoots = collectRoots(fDoc);
                                    for (const fr of fRoots) {
                                        if (scanRoot(fr)) return true;
                                    }
                                }
                            } catch(crossOriginErr) {}
                        }
                    } catch(e) {}
                    return false;
                };

                if (!runSweep()) {
                    [350, 950, 2100].forEach(function(ms) {
                        setTimeout(runSweep, ms);
                    });
                    if (!window.__dsCookieObserverInstalled && typeof MutationObserver === 'function') {
                        window.__dsCookieObserverInstalled = true;
                        let debounce = null;
                        const obs = new MutationObserver(function() {
                            const liveHref = String(window.location && window.location.href ? window.location.href : '');
                            if (window.__dsCookieAcceptedUrl === liveHref) return;
                            if (Date.now() > (window.__dsCookieWatchUntil || 0)) return;
                            clearTimeout(debounce);
                            debounce = setTimeout(runSweep, 220);
                        });
                        const rootTarget = document.documentElement || document.body;
                        if (rootTarget) {
                            obs.observe(rootTarget, { childList: true, subtree: true });
                        }
                    }
                }
            } catch(e) {}
        })();
    """.trimIndent()
}
