(() => {
    const dispatch = globalThis.__nativeDispatch;
    const takeQueuedScript = globalThis.__nativeTakeQueuedScript;
    delete globalThis.__nativeDispatch;
    delete globalThis.__nativeTakeQueuedScript;
    const evalScript = globalThis.eval;

    const toNativeArgument = (value) => {
        if (value === undefined || value === null) return null;
        if (value instanceof ArrayBuffer) return new Uint8Array(value);
        if (ArrayBuffer.isView(value)) return new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
        if (typeof value === 'object' || typeof value === 'function' || typeof value === 'symbol') return String(value);
        return value;
    };

    const call = (name, method, args) => {
        const result = dispatch(name, method, Array.from(args, toNativeArgument));
        let script;
        while ((script = takeQueuedScript()) !== null) {
            try {
                evalScript(script);
            } catch (e) {
                globalThis._Pebble.onError(String(e), 'native callback');
            }
        }
        return result;
    };

    globalThis.__registerNativeInterface = (name, methods) => {
        const target = {};
        methods.forEach((method) => {
            target[method] = function () {
                return call(name, method, arguments);
            };
        });
        globalThis[name] = target;
    };

    globalThis.__shimLocalStorage = () => {
        const native = globalThis.localStorage;
        const storage = Object.create(native, {
            length: { get: () => native.getLength() },
        });
        globalThis.localStorage = new Proxy(Object.create(storage), {
            get: (target, key) => {
                if (typeof key === 'symbol' || key in target) return target[key];
                const value = native.getItem(key);
                return value === null ? undefined : value;
            },
            set: (target, key, value) => {
                native.setItem(key, value);
                return true;
            },
            has: (target, key) => key in target || (typeof key === 'string' && native.getItem(key) !== null),
            deleteProperty: (target, key) => {
                native.removeItem(key);
                return true;
            },
            ownKeys: () => Array.from({ length: native.getLength() }, (_, index) => native.key(index)),
            getOwnPropertyDescriptor: (target, key) => {
                const value = typeof key === 'string' ? native.getItem(key) : null;
                return value === null
                    ? undefined
                    : { value, writable: true, enumerable: true, configurable: true };
            },
        });
        globalThis.__localStorageShimmed = true;
    };

    const ignore = () => {};
    globalThis.console = { log: ignore, warn: ignore, error: ignore, info: ignore, debug: ignore, trace: ignore };
})();
