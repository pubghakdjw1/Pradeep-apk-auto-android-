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
    ) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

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
                if (el.id) return '#' + CSS.escape(el.id);
                if (el.name) return el.tagName.toLowerCase() + '[name="' + el.name.replace(/"/g, '\\"') + '"]';
                if (el.placeholder) return el.tagName.toLowerCase() + '[placeholder="' + el.placeholder.replace(/"/g, '\\"') + '"]';
                const all = Array.from(document.querySelectorAll(el.tagName));
                const idx = all.indexOf(el);
                return el.tagName.toLowerCase() + ':nth-of-type(' + (idx + 1) + ')';
            };

            window.__dsClassifyField = classifyField;
            window.__dsBuildSelector = buildSelector;

            let debounceTimer = null;
            const notify = (el, isInput) => {
                if (!el || !window.DroidSpaceBridge) return;
                const tag = (el.tagName || '').toUpperCase();
                if (tag !== 'INPUT' && tag !== 'TEXTAREA' && tag !== 'SELECT') return;
                const type = (el.type || '').toLowerCase();
                if (['hidden', 'submit', 'button', 'reset', 'file'].includes(type)) return;
                const selector = buildSelector(el);
                const cat = classifyField(el);
                const key = cat + '::' + selector;
                const val = (el.value !== undefined && el.value !== null) ? String(el.value) : '';
                window.DroidSpaceBridge.onFormEvent(key, selector, cat, val, isInput);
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
        })();
    """.trimIndent()

    fun buildApplySyncedInputJs(
        selectorHint: String,
        category: FormFieldCategory,
        valueToApply: String
    ): String {
        val safeSelector = JSONObject.quote(selectorHint)
        val safeCategory = JSONObject.quote(category.name)
        val safeValue = JSONObject.quote(valueToApply)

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
                            el.style.outline = '2px solid #22D3EE';
                            setTimeout(() => { el.style.outline = prevBorder; }, 700);
                        } catch(e) {}
                    };

                    let el = null;
                    try { el = document.querySelector($safeSelector); } catch(e) {}
                    if (!el && window.__dsClassifyField) {
                        const candidates = document.querySelectorAll('input, textarea, select');
                        for (const c of candidates) {
                            if (window.__dsClassifyField(c) === $safeCategory) {
                                el = c;
                                break;
                            }
                        }
                    }
                    if (el) {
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
}
