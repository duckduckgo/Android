/*! © DuckDuckGo ContentScopeScripts android https://github.com/duckduckgo/content-scope-scripts/ */
"use strict";
(() => {
  var __create = Object.create;
  var __defProp = Object.defineProperty;
  var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
  var __getOwnPropNames = Object.getOwnPropertyNames;
  var __getProtoOf = Object.getPrototypeOf;
  var __hasOwnProp = Object.prototype.hasOwnProperty;
  var __typeError = (msg) => {
    throw TypeError(msg);
  };
  var __defNormalProp = (obj, key, value) => key in obj ? __defProp(obj, key, { enumerable: true, configurable: true, writable: true, value }) : obj[key] = value;
  var __commonJS = (cb, mod) => function __require() {
    try {
      return mod || (0, cb[__getOwnPropNames(cb)[0]])((mod = { exports: {} }).exports, mod), mod.exports;
    } catch (e) {
      throw mod = 0, e;
    }
  };
  var __copyProps = (to, from, except, desc) => {
    if (from && typeof from === "object" || typeof from === "function") {
      for (let key of __getOwnPropNames(from))
        if (!__hasOwnProp.call(to, key) && key !== except)
          __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
    }
    return to;
  };
  var __toESM = (mod, isNodeMode, target) => (target = mod != null ? __create(__getProtoOf(mod)) : {}, __copyProps(
    // If the importer is in node compatibility mode or this is not an ESM
    // file that has been converted to a CommonJS file using a Babel-
    // compatible transform (i.e. "__esModule" has not been set), then set
    // "default" to the CommonJS "module.exports" for node compatibility.
    isNodeMode || !mod || !mod.__esModule ? __defProp(target, "default", { value: mod, enumerable: true }) : target,
    mod
  ));
  var __publicField = (obj, key, value) => __defNormalProp(obj, typeof key !== "symbol" ? key + "" : key, value);
  var __accessCheck = (obj, member, msg) => member.has(obj) || __typeError("Cannot " + msg);
  var __privateIn = (member, obj) => Object(obj) !== obj ? __typeError('Cannot use the "in" operator on this value') : member.has(obj);
  var __privateGet = (obj, member, getter) => (__accessCheck(obj, member, "read from private field"), getter ? getter.call(obj) : member.get(obj));
  var __privateAdd = (obj, member, value) => member.has(obj) ? __typeError("Cannot add the same private member more than once") : member instanceof WeakSet ? member.add(obj) : member.set(obj, value);
  var __privateSet = (obj, member, value, setter) => (__accessCheck(obj, member, "write to private field"), setter ? setter.call(obj, value) : member.set(obj, value), value);
  var __privateMethod = (obj, member, method) => (__accessCheck(obj, member, "access private method"), method);
  var __privateWrapper = (obj, member, setter, getter) => ({
    set _(value) {
      __privateSet(obj, member, value, setter);
    },
    get _() {
      return __privateGet(obj, member, getter);
    }
  });

  // ../node_modules/seedrandom/lib/alea.js
  var require_alea = __commonJS({
    "../node_modules/seedrandom/lib/alea.js"(exports, module) {
      //! Copyright (C) 2010 by Johannes Baagøe <baagoe@baagoe.org>
      //!
      //! Permission is hereby granted, free of charge, to any person obtaining a copy
      //! of this software and associated documentation files (the "Software"), to deal
      //! in the Software without restriction, including without limitation the rights
      //! to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
      //! copies of the Software, and to permit persons to whom the Software is
      //! furnished to do so, subject to the following conditions:
      //!
      //! The above copyright notice and this permission notice shall be included in
      //! all copies or substantial portions of the Software.
      //!
      //! THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
      //! IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
      //! FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
      //! AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
      //! LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
      //! OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
      //! THE SOFTWARE.
      (function(global, module2, define2) {
        function Alea(seed) {
          var me2 = this, mash = Mash();
          me2.next = function() {
            var t = 2091639 * me2.s0 + me2.c * 23283064365386963e-26;
            me2.s0 = me2.s1;
            me2.s1 = me2.s2;
            return me2.s2 = t - (me2.c = t | 0);
          };
          me2.c = 1;
          me2.s0 = mash(" ");
          me2.s1 = mash(" ");
          me2.s2 = mash(" ");
          me2.s0 -= mash(seed);
          if (me2.s0 < 0) {
            me2.s0 += 1;
          }
          me2.s1 -= mash(seed);
          if (me2.s1 < 0) {
            me2.s1 += 1;
          }
          me2.s2 -= mash(seed);
          if (me2.s2 < 0) {
            me2.s2 += 1;
          }
          mash = null;
        }
        function copy2(f, t) {
          t.c = f.c;
          t.s0 = f.s0;
          t.s1 = f.s1;
          t.s2 = f.s2;
          return t;
        }
        function impl(seed, opts) {
          var xg = new Alea(seed), state = opts && opts.state, prng = xg.next;
          prng.int32 = function() {
            return xg.next() * 4294967296 | 0;
          };
          prng.double = function() {
            return prng() + (prng() * 2097152 | 0) * 11102230246251565e-32;
          };
          prng.quick = prng;
          if (state) {
            if (typeof state == "object") copy2(state, xg);
            prng.state = function() {
              return copy2(xg, {});
            };
          }
          return prng;
        }
        function Mash() {
          var n = 4022871197;
          var mash = function(data) {
            data = String(data);
            for (var i = 0; i < data.length; i++) {
              n += data.charCodeAt(i);
              var h = 0.02519603282416938 * n;
              n = h >>> 0;
              h -= n;
              h *= n;
              n = h >>> 0;
              h -= n;
              n += h * 4294967296;
            }
            return (n >>> 0) * 23283064365386963e-26;
          };
          return mash;
        }
        if (module2 && module2.exports) {
          module2.exports = impl;
        } else if (define2 && define2.amd) {
          define2(function() {
            return impl;
          });
        } else {
          this.alea = impl;
        }
      })(
        exports,
        typeof module == "object" && module,
        // present in node.js
        typeof define == "function" && define
        // present with an AMD loader
      );
    }
  });

  // ../node_modules/seedrandom/lib/xor128.js
  var require_xor128 = __commonJS({
    "../node_modules/seedrandom/lib/xor128.js"(exports, module) {
      (function(global, module2, define2) {
        function XorGen(seed) {
          var me2 = this, strseed = "";
          me2.x = 0;
          me2.y = 0;
          me2.z = 0;
          me2.w = 0;
          me2.next = function() {
            var t = me2.x ^ me2.x << 11;
            me2.x = me2.y;
            me2.y = me2.z;
            me2.z = me2.w;
            return me2.w ^= me2.w >>> 19 ^ t ^ t >>> 8;
          };
          if (seed === (seed | 0)) {
            me2.x = seed;
          } else {
            strseed += seed;
          }
          for (var k = 0; k < strseed.length + 64; k++) {
            me2.x ^= strseed.charCodeAt(k) | 0;
            me2.next();
          }
        }
        function copy2(f, t) {
          t.x = f.x;
          t.y = f.y;
          t.z = f.z;
          t.w = f.w;
          return t;
        }
        function impl(seed, opts) {
          var xg = new XorGen(seed), state = opts && opts.state, prng = function() {
            return (xg.next() >>> 0) / 4294967296;
          };
          prng.double = function() {
            do {
              var top = xg.next() >>> 11, bot = (xg.next() >>> 0) / 4294967296, result = (top + bot) / (1 << 21);
            } while (result === 0);
            return result;
          };
          prng.int32 = xg.next;
          prng.quick = prng;
          if (state) {
            if (typeof state == "object") copy2(state, xg);
            prng.state = function() {
              return copy2(xg, {});
            };
          }
          return prng;
        }
        if (module2 && module2.exports) {
          module2.exports = impl;
        } else if (define2 && define2.amd) {
          define2(function() {
            return impl;
          });
        } else {
          this.xor128 = impl;
        }
      })(
        exports,
        typeof module == "object" && module,
        // present in node.js
        typeof define == "function" && define
        // present with an AMD loader
      );
    }
  });

  // ../node_modules/seedrandom/lib/xorwow.js
  var require_xorwow = __commonJS({
    "../node_modules/seedrandom/lib/xorwow.js"(exports, module) {
      (function(global, module2, define2) {
        function XorGen(seed) {
          var me2 = this, strseed = "";
          me2.next = function() {
            var t = me2.x ^ me2.x >>> 2;
            me2.x = me2.y;
            me2.y = me2.z;
            me2.z = me2.w;
            me2.w = me2.v;
            return (me2.d = me2.d + 362437 | 0) + (me2.v = me2.v ^ me2.v << 4 ^ (t ^ t << 1)) | 0;
          };
          me2.x = 0;
          me2.y = 0;
          me2.z = 0;
          me2.w = 0;
          me2.v = 0;
          if (seed === (seed | 0)) {
            me2.x = seed;
          } else {
            strseed += seed;
          }
          for (var k = 0; k < strseed.length + 64; k++) {
            me2.x ^= strseed.charCodeAt(k) | 0;
            if (k == strseed.length) {
              me2.d = me2.x << 10 ^ me2.x >>> 4;
            }
            me2.next();
          }
        }
        function copy2(f, t) {
          t.x = f.x;
          t.y = f.y;
          t.z = f.z;
          t.w = f.w;
          t.v = f.v;
          t.d = f.d;
          return t;
        }
        function impl(seed, opts) {
          var xg = new XorGen(seed), state = opts && opts.state, prng = function() {
            return (xg.next() >>> 0) / 4294967296;
          };
          prng.double = function() {
            do {
              var top = xg.next() >>> 11, bot = (xg.next() >>> 0) / 4294967296, result = (top + bot) / (1 << 21);
            } while (result === 0);
            return result;
          };
          prng.int32 = xg.next;
          prng.quick = prng;
          if (state) {
            if (typeof state == "object") copy2(state, xg);
            prng.state = function() {
              return copy2(xg, {});
            };
          }
          return prng;
        }
        if (module2 && module2.exports) {
          module2.exports = impl;
        } else if (define2 && define2.amd) {
          define2(function() {
            return impl;
          });
        } else {
          this.xorwow = impl;
        }
      })(
        exports,
        typeof module == "object" && module,
        // present in node.js
        typeof define == "function" && define
        // present with an AMD loader
      );
    }
  });

  // ../node_modules/seedrandom/lib/xorshift7.js
  var require_xorshift7 = __commonJS({
    "../node_modules/seedrandom/lib/xorshift7.js"(exports, module) {
      (function(global, module2, define2) {
        function XorGen(seed) {
          var me2 = this;
          me2.next = function() {
            var X = me2.x, i = me2.i, t, v2, w2;
            t = X[i];
            t ^= t >>> 7;
            v2 = t ^ t << 24;
            t = X[i + 1 & 7];
            v2 ^= t ^ t >>> 10;
            t = X[i + 3 & 7];
            v2 ^= t ^ t >>> 3;
            t = X[i + 4 & 7];
            v2 ^= t ^ t << 7;
            t = X[i + 7 & 7];
            t = t ^ t << 13;
            v2 ^= t ^ t << 9;
            X[i] = v2;
            me2.i = i + 1 & 7;
            return v2;
          };
          function init2(me3, seed2) {
            var j2, w2, X = [];
            if (seed2 === (seed2 | 0)) {
              w2 = X[0] = seed2;
            } else {
              seed2 = "" + seed2;
              for (j2 = 0; j2 < seed2.length; ++j2) {
                X[j2 & 7] = X[j2 & 7] << 15 ^ seed2.charCodeAt(j2) + X[j2 + 1 & 7] << 13;
              }
            }
            while (X.length < 8) X.push(0);
            for (j2 = 0; j2 < 8 && X[j2] === 0; ++j2) ;
            if (j2 == 8) w2 = X[7] = -1;
            else w2 = X[j2];
            me3.x = X;
            me3.i = 0;
            for (j2 = 256; j2 > 0; --j2) {
              me3.next();
            }
          }
          init2(me2, seed);
        }
        function copy2(f, t) {
          t.x = f.x.slice();
          t.i = f.i;
          return t;
        }
        function impl(seed, opts) {
          if (seed == null) seed = +/* @__PURE__ */ new Date();
          var xg = new XorGen(seed), state = opts && opts.state, prng = function() {
            return (xg.next() >>> 0) / 4294967296;
          };
          prng.double = function() {
            do {
              var top = xg.next() >>> 11, bot = (xg.next() >>> 0) / 4294967296, result = (top + bot) / (1 << 21);
            } while (result === 0);
            return result;
          };
          prng.int32 = xg.next;
          prng.quick = prng;
          if (state) {
            if (state.x) copy2(state, xg);
            prng.state = function() {
              return copy2(xg, {});
            };
          }
          return prng;
        }
        if (module2 && module2.exports) {
          module2.exports = impl;
        } else if (define2 && define2.amd) {
          define2(function() {
            return impl;
          });
        } else {
          this.xorshift7 = impl;
        }
      })(
        exports,
        typeof module == "object" && module,
        // present in node.js
        typeof define == "function" && define
        // present with an AMD loader
      );
    }
  });

  // ../node_modules/seedrandom/lib/xor4096.js
  var require_xor4096 = __commonJS({
    "../node_modules/seedrandom/lib/xor4096.js"(exports, module) {
      (function(global, module2, define2) {
        function XorGen(seed) {
          var me2 = this;
          me2.next = function() {
            var w2 = me2.w, X = me2.X, i = me2.i, t, v2;
            me2.w = w2 = w2 + 1640531527 | 0;
            v2 = X[i + 34 & 127];
            t = X[i = i + 1 & 127];
            v2 ^= v2 << 13;
            t ^= t << 17;
            v2 ^= v2 >>> 15;
            t ^= t >>> 12;
            v2 = X[i] = v2 ^ t;
            me2.i = i;
            return v2 + (w2 ^ w2 >>> 16) | 0;
          };
          function init2(me3, seed2) {
            var t, v2, i, j2, w2, X = [], limit = 128;
            if (seed2 === (seed2 | 0)) {
              v2 = seed2;
              seed2 = null;
            } else {
              seed2 = seed2 + "\0";
              v2 = 0;
              limit = Math.max(limit, seed2.length);
            }
            for (i = 0, j2 = -32; j2 < limit; ++j2) {
              if (seed2) v2 ^= seed2.charCodeAt((j2 + 32) % seed2.length);
              if (j2 === 0) w2 = v2;
              v2 ^= v2 << 10;
              v2 ^= v2 >>> 15;
              v2 ^= v2 << 4;
              v2 ^= v2 >>> 13;
              if (j2 >= 0) {
                w2 = w2 + 1640531527 | 0;
                t = X[j2 & 127] ^= v2 + w2;
                i = 0 == t ? i + 1 : 0;
              }
            }
            if (i >= 128) {
              X[(seed2 && seed2.length || 0) & 127] = -1;
            }
            i = 127;
            for (j2 = 4 * 128; j2 > 0; --j2) {
              v2 = X[i + 34 & 127];
              t = X[i = i + 1 & 127];
              v2 ^= v2 << 13;
              t ^= t << 17;
              v2 ^= v2 >>> 15;
              t ^= t >>> 12;
              X[i] = v2 ^ t;
            }
            me3.w = w2;
            me3.X = X;
            me3.i = i;
          }
          init2(me2, seed);
        }
        function copy2(f, t) {
          t.i = f.i;
          t.w = f.w;
          t.X = f.X.slice();
          return t;
        }
        ;
        function impl(seed, opts) {
          if (seed == null) seed = +/* @__PURE__ */ new Date();
          var xg = new XorGen(seed), state = opts && opts.state, prng = function() {
            return (xg.next() >>> 0) / 4294967296;
          };
          prng.double = function() {
            do {
              var top = xg.next() >>> 11, bot = (xg.next() >>> 0) / 4294967296, result = (top + bot) / (1 << 21);
            } while (result === 0);
            return result;
          };
          prng.int32 = xg.next;
          prng.quick = prng;
          if (state) {
            if (state.X) copy2(state, xg);
            prng.state = function() {
              return copy2(xg, {});
            };
          }
          return prng;
        }
        if (module2 && module2.exports) {
          module2.exports = impl;
        } else if (define2 && define2.amd) {
          define2(function() {
            return impl;
          });
        } else {
          this.xor4096 = impl;
        }
      })(
        exports,
        // window object or global
        typeof module == "object" && module,
        // present in node.js
        typeof define == "function" && define
        // present with an AMD loader
      );
    }
  });

  // ../node_modules/seedrandom/lib/tychei.js
  var require_tychei = __commonJS({
    "../node_modules/seedrandom/lib/tychei.js"(exports, module) {
      (function(global, module2, define2) {
        function XorGen(seed) {
          var me2 = this, strseed = "";
          me2.next = function() {
            var b2 = me2.b, c = me2.c, d = me2.d, a2 = me2.a;
            b2 = b2 << 25 ^ b2 >>> 7 ^ c;
            c = c - d | 0;
            d = d << 24 ^ d >>> 8 ^ a2;
            a2 = a2 - b2 | 0;
            me2.b = b2 = b2 << 20 ^ b2 >>> 12 ^ c;
            me2.c = c = c - d | 0;
            me2.d = d << 16 ^ c >>> 16 ^ a2;
            return me2.a = a2 - b2 | 0;
          };
          me2.a = 0;
          me2.b = 0;
          me2.c = 2654435769 | 0;
          me2.d = 1367130551;
          if (seed === Math.floor(seed)) {
            me2.a = seed / 4294967296 | 0;
            me2.b = seed | 0;
          } else {
            strseed += seed;
          }
          for (var k = 0; k < strseed.length + 20; k++) {
            me2.b ^= strseed.charCodeAt(k) | 0;
            me2.next();
          }
        }
        function copy2(f, t) {
          t.a = f.a;
          t.b = f.b;
          t.c = f.c;
          t.d = f.d;
          return t;
        }
        ;
        function impl(seed, opts) {
          var xg = new XorGen(seed), state = opts && opts.state, prng = function() {
            return (xg.next() >>> 0) / 4294967296;
          };
          prng.double = function() {
            do {
              var top = xg.next() >>> 11, bot = (xg.next() >>> 0) / 4294967296, result = (top + bot) / (1 << 21);
            } while (result === 0);
            return result;
          };
          prng.int32 = xg.next;
          prng.quick = prng;
          if (state) {
            if (typeof state == "object") copy2(state, xg);
            prng.state = function() {
              return copy2(xg, {});
            };
          }
          return prng;
        }
        if (module2 && module2.exports) {
          module2.exports = impl;
        } else if (define2 && define2.amd) {
          define2(function() {
            return impl;
          });
        } else {
          this.tychei = impl;
        }
      })(
        exports,
        typeof module == "object" && module,
        // present in node.js
        typeof define == "function" && define
        // present with an AMD loader
      );
    }
  });

  // (disabled):crypto
  var require_crypto = __commonJS({
    "(disabled):crypto"() {
    }
  });

  // ../node_modules/seedrandom/seedrandom.js
  var require_seedrandom = __commonJS({
    "../node_modules/seedrandom/seedrandom.js"(exports, module) {
      /*!
      Copyright 2019 David Bau.
      
      Permission is hereby granted, free of charge, to any person obtaining
      a copy of this software and associated documentation files (the
      "Software"), to deal in the Software without restriction, including
      without limitation the rights to use, copy, modify, merge, publish,
      distribute, sublicense, and/or sell copies of the Software, and to
      permit persons to whom the Software is furnished to do so, subject to
      the following conditions:
      
      The above copyright notice and this permission notice shall be
      included in all copies or substantial portions of the Software.
      
      THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
      EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
      MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
      IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
      CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
      TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
      SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
      
      */
      (function(global, pool, math) {
        var width = 256, chunks = 6, digits = 52, rngname = "random", startdenom = math.pow(width, chunks), significance = math.pow(2, digits), overflow = significance * 2, mask = width - 1, nodecrypto;
        function seedrandom(seed, options, callback) {
          var key = [];
          options = options == true ? { entropy: true } : options || {};
          var shortseed = mixkey(flatten(
            options.entropy ? [seed, tostring(pool)] : seed == null ? autoseed() : seed,
            3
          ), key);
          var arc4 = new ARC4(key);
          var prng = function() {
            var n = arc4.g(chunks), d = startdenom, x2 = 0;
            while (n < significance) {
              n = (n + x2) * width;
              d *= width;
              x2 = arc4.g(1);
            }
            while (n >= overflow) {
              n /= 2;
              d /= 2;
              x2 >>>= 1;
            }
            return (n + x2) / d;
          };
          prng.int32 = function() {
            return arc4.g(4) | 0;
          };
          prng.quick = function() {
            return arc4.g(4) / 4294967296;
          };
          prng.double = prng;
          mixkey(tostring(arc4.S), pool);
          return (options.pass || callback || function(prng2, seed2, is_math_call, state) {
            if (state) {
              if (state.S) {
                copy2(state, arc4);
              }
              prng2.state = function() {
                return copy2(arc4, {});
              };
            }
            if (is_math_call) {
              math[rngname] = prng2;
              return seed2;
            } else return prng2;
          })(
            prng,
            shortseed,
            "global" in options ? options.global : this == math,
            options.state
          );
        }
        function ARC4(key) {
          var t, keylen = key.length, me2 = this, i = 0, j2 = me2.i = me2.j = 0, s = me2.S = [];
          if (!keylen) {
            key = [keylen++];
          }
          while (i < width) {
            s[i] = i++;
          }
          for (i = 0; i < width; i++) {
            s[i] = s[j2 = mask & j2 + key[i % keylen] + (t = s[i])];
            s[j2] = t;
          }
          (me2.g = function(count) {
            var t2, r = 0, i2 = me2.i, j3 = me2.j, s2 = me2.S;
            while (count--) {
              t2 = s2[i2 = mask & i2 + 1];
              r = r * width + s2[mask & (s2[i2] = s2[j3 = mask & j3 + t2]) + (s2[j3] = t2)];
            }
            me2.i = i2;
            me2.j = j3;
            return r;
          })(width);
        }
        function copy2(f, t) {
          t.i = f.i;
          t.j = f.j;
          t.S = f.S.slice();
          return t;
        }
        ;
        function flatten(obj, depth) {
          var result = [], typ = typeof obj, prop;
          if (depth && typ == "object") {
            for (prop in obj) {
              try {
                result.push(flatten(obj[prop], depth - 1));
              } catch (e) {
              }
            }
          }
          return result.length ? result : typ == "string" ? obj : obj + "\0";
        }
        function mixkey(seed, key) {
          var stringseed = seed + "", smear, j2 = 0;
          while (j2 < stringseed.length) {
            key[mask & j2] = mask & (smear ^= key[mask & j2] * 19) + stringseed.charCodeAt(j2++);
          }
          return tostring(key);
        }
        function autoseed() {
          try {
            var out;
            if (nodecrypto && (out = nodecrypto.randomBytes)) {
              out = out(width);
            } else {
              out = new Uint8Array(width);
              (global.crypto || global.msCrypto).getRandomValues(out);
            }
            return tostring(out);
          } catch (e) {
            var browser = global.navigator, plugins = browser && browser.plugins;
            return [+/* @__PURE__ */ new Date(), global, plugins, global.screen, tostring(pool)];
          }
        }
        function tostring(a2) {
          return String.fromCharCode.apply(0, a2);
        }
        mixkey(math.random(), pool);
        if (typeof module == "object" && module.exports) {
          module.exports = seedrandom;
          try {
            nodecrypto = require_crypto();
          } catch (ex) {
          }
        } else if (typeof define == "function" && define.amd) {
          define(function() {
            return seedrandom;
          });
        } else {
          math["seed" + rngname] = seedrandom;
        }
      })(
        // global: `self` in browsers (including strict mode and web workers),
        // otherwise `this` in Node and other environments
        typeof self !== "undefined" ? self : exports,
        [],
        // pool: entropy pool starts empty
        Math
        // math: package containing random, pow, and seedrandom
      );
    }
  });

  // ../node_modules/seedrandom/index.js
  var require_seedrandom2 = __commonJS({
    "../node_modules/seedrandom/index.js"(exports, module) {
      var alea = require_alea();
      var xor128 = require_xor128();
      var xorwow = require_xorwow();
      var xorshift7 = require_xorshift7();
      var xor4096 = require_xor4096();
      var tychei = require_tychei();
      var sr = require_seedrandom();
      sr.alea = alea;
      sr.xor128 = xor128;
      sr.xorwow = xorwow;
      sr.xorshift7 = xorshift7;
      sr.xor4096 = xor4096;
      sr.tychei = tychei;
      module.exports = sr;
    }
  });

  // src/captured-globals.js
  var Set2 = globalThis.Set;
  var Reflect2 = globalThis.Reflect;
  var customElementsGet = globalThis.customElements?.get.bind(globalThis.customElements);
  var customElementsDefine = globalThis.customElements?.define.bind(globalThis.customElements);
  var getOwnPropertyDescriptor = Object.getOwnPropertyDescriptor;
  var getOwnPropertyDescriptors = Object.getOwnPropertyDescriptors;
  var getPrototypeOf = Object.getPrototypeOf;
  var isArray = Array.isArray;
  var numberIsFinite = Number.isFinite;
  var numberIsNaN = Number.isNaN;
  var toString = Object.prototype.toString;
  var objectKeys = Object.keys;
  var objectEntries = Object.entries;
  var objectDefineProperty = Object.defineProperty;
  var URL2 = globalThis.URL;
  var Proxy2 = globalThis.Proxy;
  var functionToString = Function.prototype.toString;
  var TypeError2 = globalThis.TypeError;
  var Symbol2 = globalThis.Symbol;
  var hasOwnProperty = Object.prototype.hasOwnProperty;
  var dispatchEvent = globalThis.dispatchEvent?.bind(globalThis);
  var performanceNow = globalThis.performance?.now?.bind(globalThis.performance) ?? Date.now;
  var addEventListener = globalThis.addEventListener?.bind(globalThis);
  var removeEventListener = globalThis.removeEventListener?.bind(globalThis);
  var CustomEvent2 = globalThis.CustomEvent;
  var NodePrototype = globalThis.Node?.prototype;
  var Promise2 = globalThis.Promise;
  var String2 = globalThis.String;
  var Map2 = globalThis.Map;
  var mapGet = globalThis.Map.prototype.get;
  var mapHas = globalThis.Map.prototype.has;
  var mapSet = globalThis.Map.prototype.set;
  var mapDelete = globalThis.Map.prototype.delete;
  var promiseThen = globalThis.Promise.prototype.then;
  var promiseReject = globalThis.Promise.reject.bind(globalThis.Promise);
  var promiseResolve = globalThis.Promise.resolve.bind(globalThis.Promise);
  var numberToString = globalThis.Number.prototype.toString;
  var Event2 = globalThis.Event;
  var EventTarget2 = globalThis.EventTarget;
  var setTimeout2 = globalThis.setTimeout.bind(globalThis);
  var queueMicrotask = globalThis.queueMicrotask.bind(globalThis);
  var Error2 = globalThis.Error;
  var randomUUID = globalThis.crypto?.randomUUID?.bind(globalThis.crypto);
  var console2 = globalThis.console;
  var consoleLog = console2.log.bind(console2);
  var consoleWarn = console2.warn.bind(console2);
  var consoleError = console2.error.bind(console2);
  var TextEncoder = globalThis.TextEncoder;
  var TextDecoder = globalThis.TextDecoder;
  var Uint8Array2 = globalThis.Uint8Array;
  var Uint16Array = globalThis.Uint16Array;
  var Uint32Array2 = globalThis.Uint32Array;
  var JSONstringify = JSON.stringify;
  var JSONparse = JSON.parse;
  var atob = globalThis.atob?.bind(globalThis);
  var DOMException2 = globalThis.DOMException;
  var charCodeAt = globalThis.String.prototype.charCodeAt;
  var ReflectDeleteProperty = Reflect2.deleteProperty.bind(Reflect2);
  var ReflectApply = Reflect2.apply.bind(Reflect2);
  var ReflectGet = Reflect2.get.bind(Reflect2);
  var getRandomValues = globalThis.crypto?.getRandomValues?.bind(globalThis.crypto);
  var generateKey = globalThis.crypto?.subtle?.generateKey?.bind(globalThis.crypto?.subtle);
  var exportKey = globalThis.crypto?.subtle?.exportKey?.bind(globalThis.crypto?.subtle);
  var importKey = globalThis.crypto?.subtle?.importKey?.bind(globalThis.crypto?.subtle);
  var encrypt = globalThis.crypto?.subtle?.encrypt?.bind(globalThis.crypto?.subtle);
  var decrypt = globalThis.crypto?.subtle?.decrypt?.bind(globalThis.crypto?.subtle);
  var NO_ARGS = [];
  function captureGetter(prototype, name) {
    const getter = prototype && getOwnPropertyDescriptor(prototype, name)?.get;
    if (!getter) return (target) => target[name];
    return (target) => ReflectApply(getter, target, NO_ARGS);
  }

  // src/features.js
  var baseFeatures = (
    /** @type {FeatureName[]} */
    [
      "fingerprintingAudio",
      "fingerprintingBattery",
      "fingerprintingCanvas",
      "googleRejected",
      "gpc",
      "fingerprintingHardware",
      "referrer",
      "fingerprintingScreenSize",
      "fingerprintingTemporaryStorage",
      "navigatorInterface",
      "elementHiding",
      "exceptionHandler",
      "apiManipulation"
    ]
  );
  var otherFeatures = (
    /** @type {FeatureName[]} */
    [
      "clickToLoad",
      "contextMenu",
      "cookie",
      "messageBridge",
      "duckPlayer",
      "duckPlayerNative",
      "duckAiDataClearing",
      "duckAiChatHistory",
      "harmfulApis",
      "webCompat",
      "webEvents",
      "webInterferenceDetection",
      "detectorPerf",
      "windowsPermissionUsage",
      "uaChBrands",
      "brokerProtection",
      "performanceMetrics",
      "breakageReporting",
      "autofillImport",
      "favicon",
      "webTelemetry",
      "pageContext",
      "print",
      "pageObserver",
      "hover",
      "browserUiLock",
      "trackerProtection",
      "tabSuspension",
      "autofillPasskeys",
      "textSelection",
      "sitePermissionsGeolocation",
      "sitePermissionsGeolocationPolicy",
      "sitePermissionsMediaCapture",
      "chromeWebstorePatching",
      "selectionTools",
      "segmentSkip",
      "pageTranslation"
    ]
  );
  var featureConfigDependencies = {
    trackerProtection: ["contentBlocking", "trackerAllowlist", "clickToLoad"],
    breakageReporting: ["webInterferenceDetection"],
    cookie: ["adClickAttribution"],
    segmentSkip: ["webInterferenceDetection"]
  };
  var platformSupport = {
    apple: [
      "webDetectionMainWorld",
      "webCompat",
      "duckPlayerNative",
      ...baseFeatures,
      "pageContext",
      "print",
      "trackerProtection",
      "textSelection",
      "sitePermissionsGeolocation",
      "sitePermissionsMediaCapture"
    ],
    "apple-isolated": [
      "webDetection",
      "contextMenu",
      "duckPlayer",
      "duckPlayerNative",
      "breakageReporting",
      "performanceMetrics",
      "clickToLoad",
      "messageBridge",
      "favicon",
      "webEvents",
      "webInterferenceDetection",
      "detectorPerf",
      "webTelemetry",
      "pageObserver",
      "hover",
      "tabSuspension",
      "chromeWebstorePatching",
      "browserUiLock",
      "segmentSkip",
      "selectionTools",
      "sitePermissionsGeolocationPolicy"
    ],
    "apple-broker-protection": ["brokerProtection"],
    "apple-ai-clear": ["duckAiDataClearing"],
    // Its own bundle: native injects it only when the user translates a page.
    "apple-page-translation": ["pageTranslation"],
    "apple-ai-history": ["duckAiChatHistory"],
    android: [
      "webDetection",
      ...baseFeatures,
      "webCompat",
      "webEvents",
      "webInterferenceDetection",
      "detectorPerf",
      "breakageReporting",
      "duckPlayer",
      "messageBridge",
      "pageContext",
      "browserUiLock",
      "segmentSkip"
    ],
    "android-broker-protection": ["brokerProtection"],
    "android-ai-clear": ["duckAiDataClearing"],
    "android-page-translation": ["pageTranslation"],
    "android-ai-history": ["duckAiChatHistory"],
    "android-autofill-import": ["autofillImport"],
    "android-adsjs": [
      "webDetection",
      "apiManipulation",
      "webCompat",
      "fingerprintingHardware",
      "fingerprintingScreenSize",
      "fingerprintingTemporaryStorage",
      "fingerprintingAudio",
      "fingerprintingBattery",
      "gpc",
      "webEvents",
      "breakageReporting"
    ],
    windows: [
      "cookie",
      "webDetection",
      ...baseFeatures,
      "webEvents",
      "webInterferenceDetection",
      "detectorPerf",
      "webTelemetry",
      "windowsPermissionUsage",
      "uaChBrands",
      "duckPlayer",
      "brokerProtection",
      "breakageReporting",
      "messageBridge",
      "webCompat",
      "pageContext",
      "duckAiDataClearing",
      "performanceMetrics",
      "duckAiChatHistory",
      "autofillPasskeys",
      "chromeWebstorePatching",
      "selectionTools",
      "segmentSkip"
    ],
    firefox: ["cookie", "webDetection", ...baseFeatures, "clickToLoad", "webEvents", "webInterferenceDetection", "breakageReporting"],
    chrome: ["cookie", "webDetection", ...baseFeatures, "clickToLoad", "webEvents", "webInterferenceDetection", "breakageReporting"],
    "chrome-mv3": ["cookie", "webDetection", ...baseFeatures, "clickToLoad", "webEvents", "webInterferenceDetection", "breakageReporting"],
    "chrome-mv3-isolated": ["messageBridge"],
    integration: ["webDetection", ...baseFeatures, ...otherFeatures]
  };

  // src/utils.js
  var globalObj = typeof window === "undefined" ? globalThis : window;
  var Error3 = globalObj.Error;
  var messageSecret;
  var isAppleSiliconCache = null;
  var OriginalCustomEvent = typeof CustomEvent === "undefined" ? null : CustomEvent;
  var originalWindowDispatchEvent = typeof window === "undefined" ? null : window.dispatchEvent.bind(window);
  function registerMessageSecret(secret) {
    messageSecret = secret;
  }
  function getInjectionElement() {
    return document.head || document.documentElement;
  }
  function createStyleElement(css) {
    const style = document.createElement("style");
    style.innerText = css;
    return style;
  }
  function injectGlobalStyles(css) {
    const style = createStyleElement(css);
    getInjectionElement().appendChild(style);
  }
  function getGlobal() {
    return globalObj;
  }
  function nextRandom(v2) {
    return Math.abs(v2 >> 1 | (v2 << 62 ^ v2 << 61) & ~(~0 << 63) << 62);
  }
  var exemptionLists = {};
  function shouldExemptUrl(type, url) {
    const list = exemptionLists[type];
    if (!list) return false;
    for (const regex of list) {
      if (regex.test(url)) {
        return true;
      }
    }
    return false;
  }
  var debug = false;
  function initStringExemptionLists(args) {
    const { stringExemptionLists } = args;
    debug = args.debug || false;
    for (const type in stringExemptionLists) {
      exemptionLists[type] = [];
      const exemptions = stringExemptionLists[type];
      if (!exemptions) continue;
      for (const stringExemption of exemptions) {
        exemptionLists[type].push(new RegExp(stringExemption));
      }
    }
  }
  function isBeingFramed() {
    if (globalThis.location && "ancestorOrigins" in globalThis.location) {
      return globalThis.location.ancestorOrigins.length > 0;
    }
    return globalThis.top !== globalThis.window;
  }
  function getTabUrl() {
    let framingURLString = null;
    try {
      framingURLString = globalThis.top.location.href;
    } catch {
      framingURLString = getTopLevelOriginFromFrameAncestors() ?? globalThis.document.referrer;
    }
    let framingURL;
    try {
      framingURL = new URL(framingURLString);
    } catch {
      framingURL = null;
    }
    return framingURL;
  }
  function getTopLevelOriginFromFrameAncestors() {
    if ("ancestorOrigins" in globalThis.location && globalThis.location.ancestorOrigins.length) {
      return globalThis.location.ancestorOrigins.item(globalThis.location.ancestorOrigins.length - 1);
    }
    return null;
  }
  function getTabHostname() {
    const topURLString = getTabUrl()?.hostname;
    return topURLString || null;
  }
  function matchHostname(hostname, exceptionDomain) {
    return hostname === exceptionDomain || hostname.endsWith(`.${exceptionDomain}`);
  }
  var lineTest = /(\()?(https?:[^)]+):[0-9]+:[0-9]+(\))?/;
  function getStackTraceUrls(stack) {
    const urls = new Set2();
    if (!stack) return urls;
    try {
      const errorLines = stack.split("\n");
      for (const line of errorLines) {
        const res = line.match(lineTest);
        if (res && res[2]) {
          urls.add(new URL(res[2], location.href));
        }
      }
    } catch (e) {
    }
    return urls;
  }
  function getStackTraceOrigins(stack) {
    const urls = getStackTraceUrls(stack);
    const origins = new Set2();
    for (const url of urls) {
      origins.add(url.hostname);
    }
    return origins;
  }
  function shouldExemptMethod(type) {
    const typeExemptions = exemptionLists[type];
    if (!typeExemptions || typeExemptions.length === 0) {
      return false;
    }
    const stack = getStack();
    if (!stack) return false;
    const errorFiles = getStackTraceUrls(stack);
    for (const path of errorFiles) {
      if (shouldExemptUrl(type, path.href)) {
        return true;
      }
    }
    return false;
  }
  function iterateDataKey(key, callback) {
    let item = key.charCodeAt(0);
    for (let i = 0; i < key.length; i++) {
      let byte = key.charCodeAt(i);
      for (let j2 = 8; j2 >= 0; j2--) {
        const res = callback(item, byte);
        if (res === null) {
          return;
        }
        item = nextRandom(item);
        byte = byte >> 1;
      }
    }
  }
  function isFeatureBroken(args, feature) {
    const isFeatureEnabled = args.site.enabledFeatures?.includes(feature) ?? false;
    if (isPlatformSpecificFeature(feature)) {
      return !isFeatureEnabled;
    }
    return args.site.isBroken || args.site.allowlisted || !isFeatureEnabled;
  }
  function isValidSelector(selector) {
    try {
      document.createDocumentFragment().querySelector(selector);
      return true;
    } catch {
      return false;
    }
  }
  function camelcase(dashCaseText) {
    return dashCaseText.replace(/-(.)/g, (_2, letter) => {
      return letter.toUpperCase();
    });
  }
  function isAppleSilicon() {
    if (isAppleSiliconCache !== null) {
      return isAppleSiliconCache;
    }
    const canvas = document.createElement("canvas");
    const gl = canvas.getContext("webgl");
    const compressedTextureValue = gl?.getSupportedExtensions()?.indexOf("WEBGL_compressed_texture_etc");
    isAppleSiliconCache = typeof compressedTextureValue === "number" && compressedTextureValue !== -1;
    return isAppleSiliconCache;
  }
  function processAttrByCriteria(configSetting) {
    let bestOption;
    for (const item of configSetting) {
      if (item.criteria) {
        if (item.criteria.arch === "AppleSilicon" && isAppleSilicon()) {
          bestOption = item;
          break;
        }
      } else {
        bestOption = item;
      }
    }
    return bestOption;
  }
  var functionMap = {
    /** Useful for debugging APIs in the wild, shouldn't be used */
    debug: (...args) => {
      console.log("debugger", ...args);
      debugger;
    },
    noop: () => {
    }
  };
  function processAttr(configSetting, defaultValue) {
    if (typeof defaultValue === "number" && isNaN(defaultValue)) {
      defaultValue = void 0;
    }
    if (configSetting === void 0) {
      return defaultValue;
    }
    const configSettingType = typeof configSetting;
    switch (configSettingType) {
      case "object":
        if (Array.isArray(configSetting)) {
          const selectedSetting = processAttrByCriteria(configSetting);
          if (selectedSetting === void 0) {
            return defaultValue;
          }
          return processAttr(selectedSetting, defaultValue);
        }
        if (!configSetting.type) {
          return defaultValue;
        }
        if (configSetting.type === "function") {
          if (configSetting.functionName && functionMap[configSetting.functionName]) {
            return functionMap[configSetting.functionName];
          }
          if (configSetting.functionValue) {
            const functionValue = configSetting.functionValue;
            return () => processAttr(functionValue, void 0);
          }
        }
        if (configSetting.type === "undefined") {
          return void 0;
        }
        if (configSetting.async) {
          return DDGPromise.resolve(configSetting.value);
        }
        return configSetting.value;
      default:
        return defaultValue;
    }
  }
  function getStack() {
    return new Error3().stack;
  }
  function debugSerialize(argsArray) {
    const maxSerializedSize = 1e3;
    const serializedArgs = argsArray.map((arg) => {
      try {
        const serializableOut = JSON.stringify(arg);
        if (serializableOut.length > maxSerializedSize) {
          return `<truncated, length: ${serializableOut.length}, value: ${serializableOut.substring(0, maxSerializedSize)}...>`;
        }
        return serializableOut;
      } catch (e) {
        return "<unserializable>";
      }
    });
    return JSON.stringify(serializedArgs);
  }
  var DDGProxy = class {
    /**
     * @param {import('./content-feature').default} feature
     * @param {P} objectScope
     * @param {K} property
     * @param {ProxyObject<P, K>} proxyObject
     */
    constructor(feature, objectScope, property, proxyObject) {
      this.objectScope = objectScope;
      this.property = property;
      this.feature = feature;
      this.featureName = feature.name;
      this.camelFeatureName = camelcase(this.featureName);
      const outputHandler = (...args) => {
        this.feature.addDebugFlag();
        const isExempt = shouldExemptMethod(this.camelFeatureName);
        if (debug) {
          postDebugMessage(this.camelFeatureName, {
            isProxy: true,
            action: isExempt ? "ignore" : "restrict",
            kind: this.property,
            documentUrl: document.location.href,
            stack: getStack(),
            args: debugSerialize(args[2])
          });
        }
        if (isExempt) {
          return DDGReflect.apply(args[0], args[1], args[2]);
        }
        return proxyObject.apply(...args);
      };
      const getMethod = (target, prop, receiver) => {
        this.feature.addDebugFlag();
        if (prop === "toString") {
          const method = Reflect.get(target, prop, receiver).bind(target);
          Object.defineProperty(method, "toString", {
            value: String.toString.bind(String.toString),
            enumerable: false
          });
          return method;
        }
        return DDGReflect.get(target, prop, receiver);
      };
      this._native = objectScope[property];
      const handler = {};
      handler.apply = outputHandler;
      handler.get = getMethod;
      this.internal = new globalObj.Proxy(objectScope[property], handler);
    }
    // Actually apply the proxy to the native property
    overload() {
      Reflect.set(this.objectScope, this.property, this.internal);
    }
    overloadDescriptor() {
      this.feature.defineProperty(this.objectScope, this.property, {
        value: this.internal,
        writable: true,
        enumerable: true,
        configurable: true
      });
    }
  };
  var maxCounter = /* @__PURE__ */ new Map();
  function numberOfTimesDebugged(feature) {
    const current = maxCounter.get(feature) ?? 0;
    maxCounter.set(feature, current + 1);
    return current + 1;
  }
  var DEBUG_MAX_TIMES = 5e3;
  function postDebugMessage(feature, message, allowNonDebug = false) {
    if (!debug && !allowNonDebug) {
      return;
    }
    if (numberOfTimesDebugged(feature) > DEBUG_MAX_TIMES) {
      return;
    }
    if (message.stack) {
      const scriptOrigins = [...getStackTraceOrigins(message.stack)];
      message.scriptOrigins = scriptOrigins;
    }
    globalObj.postMessage({
      action: feature,
      message
    });
  }
  var DDGPromise = globalObj.Promise;
  var DDGReflect = globalObj.Reflect;
  function isUnprotectedDomain(topLevelHostname, featureList) {
    let unprotectedDomain = false;
    if (!topLevelHostname) {
      return false;
    }
    const domainParts = topLevelHostname.split(".");
    if (domainParts.length === 1) {
      return featureList.some((entry) => entry.domain === topLevelHostname);
    }
    while (domainParts.length > 1 && !unprotectedDomain) {
      const partialDomain = domainParts.join(".");
      unprotectedDomain = featureList.filter((domain) => domain.domain === partialDomain).length > 0;
      domainParts.shift();
    }
    return unprotectedDomain;
  }
  function computeLimitedSiteObject() {
    const tabURL = getTabUrl();
    return {
      domain: tabURL?.hostname || null,
      url: tabURL?.href || null
    };
  }
  function getPlatformVersion(preferences) {
    if (preferences.platform?.version !== void 0 && preferences.platform?.version !== "") {
      return preferences.platform.version;
    }
    if (preferences.versionNumber) {
      return preferences.versionNumber;
    }
    if (preferences.versionString) {
      return preferences.versionString;
    }
    return void 0;
  }
  function parseVersionString(versionString) {
    return versionString.split(".").map(Number);
  }
  function satisfiesMinVersion(minVersionString, applicationVersionString) {
    const minVersions = parseVersionString(minVersionString);
    const currentVersions = parseVersionString(applicationVersionString);
    const maxLength = Math.max(minVersions.length, currentVersions.length);
    for (let i = 0; i < maxLength; i++) {
      const minNumberPart = minVersions[i] || 0;
      const currentVersionPart = currentVersions[i] || 0;
      if (currentVersionPart > minNumberPart) {
        return true;
      }
      if (currentVersionPart < minNumberPart) {
        return false;
      }
    }
    return true;
  }
  function isSupportedVersion(minSupportedVersion, currentVersion) {
    if (typeof currentVersion === "string" && typeof minSupportedVersion === "string") {
      if (satisfiesMinVersion(minSupportedVersion, currentVersion)) {
        return true;
      }
    } else if (typeof currentVersion === "number" && typeof minSupportedVersion === "number") {
      if (minSupportedVersion <= currentVersion) {
        return true;
      }
    }
    return false;
  }
  function isMaxSupportedVersion(maxSupportedVersion, currentVersion) {
    if (typeof currentVersion === "string" && typeof maxSupportedVersion === "string") {
      if (satisfiesMinVersion(currentVersion, maxSupportedVersion)) {
        return true;
      }
    } else if (typeof currentVersion === "number" && typeof maxSupportedVersion === "number") {
      if (maxSupportedVersion >= currentVersion) {
        return true;
      }
    }
    return false;
  }
  function processConfig(data, userList, preferences, platformSpecificFeatures2 = [], injectName = "android") {
    const bundledFeatureNames = injectName ? platformSupport[injectName] : void 0;
    if (bundledFeatureNames) {
      data = pruneConfigFeatures(data, bundledFeatureNames, featureConfigDependencies);
    }
    const topLevelHostname = getTabHostname();
    const site = computeLimitedSiteObject();
    const allowlisted = userList.filter((domain) => domain === topLevelHostname).length > 0;
    const output = { ...preferences };
    if (output.platform) {
      const version = getPlatformVersion(preferences);
      if (version) {
        output.platform.version = version;
      }
    }
    const enabledFeatures = computeEnabledFeatures(data, topLevelHostname, preferences.platform, platformSpecificFeatures2);
    const isBroken = isUnprotectedDomain(topLevelHostname, data.unprotectedTemporary);
    output.site = Object.assign(site, {
      isBroken,
      allowlisted,
      enabledFeatures
    });
    output.featureSettings = parseFeatureSettings(data, enabledFeatures);
    output.bundledConfig = data;
    output.messagingContextName = output.messagingContextName || "contentScopeScripts";
    return output;
  }
  function getLoadArgs(processedConfig) {
    const { platform, site, bundledConfig, messagingConfig, messageSecret: messageSecret2, messagingContextName, currentCohorts } = processedConfig;
    return { platform, site, bundledConfig, messagingConfig, messageSecret: messageSecret2, messagingContextName, currentCohorts };
  }
  function isStateEnabled(state, platform) {
    switch (state) {
      case "enabled":
        return true;
      case "disabled":
        return false;
      case "internal":
        return platform?.internal === true;
      case "preview":
        return platform?.preview === true;
      default:
        return false;
    }
  }
  function pruneConfigFeatures(data, featureNames, dependencies = {}) {
    if (!data?.features) return data;
    const keep = new Set2(featureNames);
    for (const featureName of featureNames) {
      for (const dependency of dependencies[featureName] ?? []) {
        keep.add(dependency);
      }
    }
    const features = {};
    for (const [featureName, feature] of Object.entries(data.features)) {
      if (keep.has(featureName)) {
        features[featureName] = feature;
      }
    }
    return { ...data, features };
  }
  function computeEnabledFeatures(data, topLevelHostname, platform, platformSpecificFeatures2 = []) {
    const remoteFeatureNames = Object.keys(data.features);
    const platformSpecificFeaturesNotInRemoteConfig = platformSpecificFeatures2.filter(
      (featureName) => !remoteFeatureNames.includes(featureName)
    );
    const enabledFeatures = remoteFeatureNames.filter((featureName) => {
      const feature = data.features[featureName];
      if (!feature) return false;
      if (feature.minSupportedVersion && platform?.version) {
        if (!isSupportedVersion(feature.minSupportedVersion, platform.version)) {
          return false;
        }
      }
      if (feature.maxSupportedVersion && platform?.version) {
        if (!isMaxSupportedVersion(feature.maxSupportedVersion, platform.version)) {
          return false;
        }
      }
      if (isSelfGatingFeature(featureName)) {
        return isStateEnabled(feature.state, platform);
      }
      return isStateEnabled(feature.state, platform) && !isUnprotectedDomain(topLevelHostname, feature.exceptions);
    }).concat(platformSpecificFeaturesNotInRemoteConfig);
    return enabledFeatures;
  }
  function parseFeatureSettings(data, enabledFeatures) {
    const featureSettings = {};
    const remoteFeatureNames = Object.keys(data.features);
    remoteFeatureNames.forEach((featureName) => {
      if (!enabledFeatures.includes(featureName)) {
        return;
      }
      const feature = data.features[featureName];
      if (!feature) return;
      featureSettings[featureName] = feature.settings;
    });
    return featureSettings;
  }
  function isGloballyDisabled(args) {
    return args.site.allowlisted || args.site.isBroken;
  }
  var platformSpecificFeatures = [
    "contextMenu",
    "navigatorInterface",
    "windowsPermissionUsage",
    "messageBridge",
    "favicon",
    "breakageReporting",
    "print",
    "webInterferenceDetection",
    "webDetection",
    "webDetectionMainWorld",
    "webEvents",
    "detectorPerf",
    "pageObserver",
    "hover",
    "trackerProtection",
    // only enabled on apple platforms
    "textSelection",
    "uaChBrands",
    "chromeWebstorePatching",
    "selectionTools",
    "pageTranslation",
    // native triggers it; runs without a config entry and on sites with protections off
    // iOS site permissions stay inert until native code injects their settings
    "sitePermissionsGeolocation",
    "sitePermissionsGeolocationPolicy",
    "sitePermissionsMediaCapture"
  ];
  var selfGatingFeatures = ["trackerProtection", "uaChBrands"];
  function isPlatformSpecificFeature(featureName) {
    return platformSpecificFeatures.includes(
      /** @type {import('./features.js').FeatureName} */
      featureName
    );
  }
  function isSelfGatingFeature(featureName) {
    return selfGatingFeatures.includes(
      /** @type {import('./features.js').FeatureName} */
      featureName
    );
  }
  function createCustomEvent(eventName, eventDetail) {
    return new OriginalCustomEvent(eventName, eventDetail);
  }
  function legacySendMessage(messageType, options) {
    return originalWindowDispatchEvent && originalWindowDispatchEvent(
      createCustomEvent("sendMessageProxy" + messageSecret, { detail: JSON.stringify({ messageType, options }) })
    );
  }
  function isDuckAi() {
    const tabUrl = getTabUrl();
    const domains = ["duckduckgo.com", "duck.ai", "duck.co"];
    if (tabUrl?.hostname && domains.some((domain) => matchHostname(tabUrl?.hostname, domain))) {
      const url = new URL(tabUrl?.href);
      return url.searchParams.has("duckai") || url.searchParams.get("ia") === "chat";
    }
    return false;
  }

  // src/performance.js
  var PerformanceMonitor = class {
    constructor() {
      this.marks = [];
    }
    /**
     * Create performance marker
     * @param {string} name
     * @returns {PerformanceMark}
     */
    mark(name) {
      const mark = new PerformanceMark(name);
      this.marks.push(mark);
      return mark;
    }
    /**
     * Measure all performance markers
     */
    measureAll() {
      this.marks.forEach((mark) => {
        mark.measure();
      });
    }
  };
  var PerformanceMark = class {
    /**
     * @param {string} name
     */
    constructor(name) {
      this.name = name;
      performance.mark(this.name + "Start");
    }
    end() {
      performance.mark(this.name + "End");
    }
    measure() {
      performance.measure(this.name, this.name + "Start", this.name + "End");
    }
  };

  // src/wrapper-utils.js
  var ddgShimMark = /* @__PURE__ */ Symbol("ddgShimMark");
  function defineProperty(object, propertyName, descriptor) {
    objectDefineProperty(object, propertyName, descriptor);
  }
  function wrapToString(newFn, origFn, mockValue) {
    if (typeof newFn !== "function" || typeof origFn !== "function") {
      return newFn;
    }
    return new Proxy(newFn, { get: toStringGetTrap(origFn, mockValue) });
  }
  function toStringGetTrap(targetFn, mockValue) {
    return function get(target, prop, receiver) {
      if (prop === "toString") {
        const origToString = Reflect.get(targetFn, "toString", targetFn);
        const toStringProxy = new Proxy(origToString, {
          apply(target2, thisArg, argumentsList) {
            if (thisArg === receiver) {
              if (mockValue) {
                return mockValue;
              }
              return Reflect.apply(target2, targetFn, argumentsList);
            } else {
              return Reflect.apply(target2, thisArg, argumentsList);
            }
          },
          get(target2, prop2, receiver2) {
            if (prop2 === "toString") {
              const origToStringToString = Reflect.get(origToString, "toString", origToString);
              const toStringToStringProxy = new Proxy(origToStringToString, {
                apply(target3, thisArg, argumentsList) {
                  if (thisArg === toStringProxy) {
                    return Reflect.apply(target3, origToString, argumentsList);
                  } else {
                    return Reflect.apply(target3, thisArg, argumentsList);
                  }
                }
              });
              return toStringToStringProxy;
            }
            return Reflect.get(target2, prop2, receiver2);
          }
        });
        return toStringProxy;
      }
      return Reflect.get(target, prop, receiver);
    };
  }
  function wrapFunction(functionValue, realTarget) {
    return new Proxy(realTarget, {
      get(target, prop, receiver) {
        if (prop === "toString") {
          const method = Reflect.get(target, prop, receiver).bind(target);
          Object.defineProperty(method, "toString", {
            value: functionToString.bind(functionToString),
            enumerable: false
          });
          return method;
        }
        return Reflect.get(target, prop, receiver);
      },
      apply(_2, thisArg, argumentsList) {
        return Reflect.apply(functionValue, thisArg, argumentsList);
      }
    });
  }
  function mergePropertyDescriptors(origDescriptor, partialDescriptor) {
    if ("value" in origDescriptor && "value" in partialDescriptor || "get" in origDescriptor && "get" in partialDescriptor || "set" in origDescriptor && "set" in partialDescriptor) {
      const merged = {
        ...origDescriptor,
        ...partialDescriptor
      };
      if ("value" in merged) {
        return (
          /** @type {import('./wrapper-utils').StrictPropertyDescriptor} */
          {
            value: merged.value,
            writable: typeof merged.writable === "boolean" ? merged.writable : true,
            configurable: typeof merged.configurable === "boolean" ? merged.configurable : true,
            enumerable: typeof merged.enumerable === "boolean" ? merged.enumerable : true
          }
        );
      }
      return (
        /** @type {import('./wrapper-utils').StrictPropertyDescriptor} */
        {
          get: merged.get,
          set: merged.set,
          configurable: typeof merged.configurable === "boolean" ? merged.configurable : true,
          enumerable: typeof merged.enumerable === "boolean" ? merged.enumerable : true
        }
      );
    }
    return void 0;
  }
  function wrapProperty(object, propertyName, descriptor, definePropertyFn) {
    if (!object) {
      return;
    }
    const origDescriptor = getOwnPropertyDescriptor(object, propertyName);
    if (!origDescriptor) {
      return;
    }
    const merged = mergePropertyDescriptors(origDescriptor, descriptor);
    if (!merged) {
      throw new Error(`Property descriptor for ${propertyName} may only include the following keys: ${objectKeys(origDescriptor)}`);
    }
    definePropertyFn(object, propertyName, merged);
    return origDescriptor;
  }
  function wrapMethod(object, propertyName, wrapperFn, definePropertyFn) {
    if (!object) {
      return;
    }
    const origDescriptor = getOwnPropertyDescriptor(object, propertyName);
    if (!origDescriptor) {
      return;
    }
    const origFn = origDescriptor.value;
    if (!origFn || typeof origFn !== "function") {
      throw new Error(`Property ${propertyName} does not look like a method`);
    }
    const newFn = wrapToString(
      /** @this {any} */
      function() {
        return wrapperFn.call(this, origFn, ...arguments);
      },
      origFn
    );
    definePropertyFn(object, propertyName, {
      ...origDescriptor,
      value: newFn
    });
    maskMethodIdentity(object, propertyName, origDescriptor);
    return origDescriptor;
  }
  function maskMethodIdentity(object, propertyName, origDescriptor) {
    try {
      const origFn = (
        /** @type {{ value?: unknown } | undefined} */
        origDescriptor?.value
      );
      const wrappedFn = (
        /** @type {{ value?: unknown } | undefined} */
        getOwnPropertyDescriptor(object, propertyName)?.value
      );
      if (typeof origFn !== "function" || typeof wrappedFn !== "function") {
        return;
      }
      objectDefineProperty(wrappedFn, "name", { value: origFn.name, configurable: true });
      objectDefineProperty(wrappedFn, "length", { value: origFn.length, configurable: true });
    } catch {
    }
  }
  function shimInterface(interfaceName, ImplClass, options, definePropertyFn, injectName) {
    const g = globalThis;
    if (injectName === "integration") {
      if (!g.origInterfaceDescriptors) g.origInterfaceDescriptors = {};
      const descriptor = Object.getOwnPropertyDescriptor(globalThis, interfaceName);
      g.origInterfaceDescriptors[interfaceName] = descriptor;
      g.ddgShimMark = ddgShimMark;
    }
    const defaultOptions = {
      allowConstructorCall: false,
      disallowConstructor: false,
      constructorErrorMessage: "Illegal constructor",
      wrapToString: true
    };
    const fullOptions = {
      interfaceDescriptorOptions: { writable: true, enumerable: false, configurable: true, value: ImplClass },
      ...defaultOptions,
      ...options
    };
    const proxyHandler = {};
    if (fullOptions.allowConstructorCall) {
      proxyHandler.apply = function(target, _thisArg, argumentsList) {
        return Reflect.construct(target, argumentsList, target);
      };
    }
    if (fullOptions.disallowConstructor) {
      proxyHandler.construct = function() {
        throw new TypeError(fullOptions.constructorErrorMessage);
      };
    }
    if (fullOptions.wrapToString) {
      for (const [prop, descriptor] of objectEntries(getOwnPropertyDescriptors(ImplClass.prototype))) {
        if (prop !== "constructor" && descriptor.writable && typeof descriptor.value === "function") {
          ImplClass.prototype[prop] = new Proxy(descriptor.value, {
            get: toStringGetTrap(descriptor.value, `function ${prop}() { [native code] }`)
          });
        }
      }
      Object.assign(proxyHandler, {
        get: toStringGetTrap(ImplClass, `function ${interfaceName}() { [native code] }`)
      });
    }
    const Interface = new Proxy(ImplClass, proxyHandler);
    if (ImplClass.prototype?.constructor === ImplClass) {
      const descriptor = getOwnPropertyDescriptor(ImplClass.prototype, "constructor");
      if (descriptor.writable) {
        ImplClass.prototype.constructor = Interface;
      }
    }
    if (injectName === "integration") {
      definePropertyFn(ImplClass, ddgShimMark, {
        value: true,
        configurable: false,
        enumerable: false,
        writable: false
      });
    }
    definePropertyFn(ImplClass, "name", {
      value: interfaceName,
      configurable: true,
      enumerable: false,
      writable: false
    });
    definePropertyFn(globalThis, interfaceName, { ...fullOptions.interfaceDescriptorOptions, value: Interface });
  }
  function shimProperty(baseObject, propertyName, implInstance, readOnly, definePropertyFn, injectName) {
    const ImplClass = implInstance.constructor;
    const g = globalThis;
    if (injectName === "integration") {
      if (!g.origPropDescriptors) g.origPropDescriptors = [];
      const descriptor2 = Object.getOwnPropertyDescriptor(baseObject, propertyName);
      g.origPropDescriptors.push([baseObject, propertyName, descriptor2]);
      g.ddgShimMark = ddgShimMark;
      if (ImplClass[ddgShimMark] !== true) {
        throw new TypeError("implInstance must be an instance of a shimmed class");
      }
    }
    const proxiedInstance = new Proxy(implInstance, {
      get: toStringGetTrap(implInstance, `[object ${ImplClass.name}]`)
    });
    let descriptor;
    if (readOnly) {
      const getter = function get() {
        return proxiedInstance;
      };
      const proxiedGetter = new Proxy(getter, {
        get: toStringGetTrap(getter, `function get ${propertyName}() { [native code] }`)
      });
      descriptor = {
        configurable: true,
        enumerable: true,
        get: proxiedGetter
      };
    } else {
      descriptor = {
        configurable: true,
        enumerable: true,
        writable: true,
        value: proxiedInstance
      };
    }
    definePropertyFn(baseObject, propertyName, descriptor);
  }

  // ../messaging/lib/windows.js
  var WindowsMessagingTransport = class {
    /**
     * @param {WindowsMessagingConfig} config
     * @param {import('../index.js').MessagingContext} messagingContext
     * @internal
     */
    constructor(config, messagingContext) {
      this.messagingContext = messagingContext;
      this.config = config;
      this.globals = {
        window,
        JSONparse: window.JSON.parse,
        JSONstringify: window.JSON.stringify,
        Promise: window.Promise,
        Error: window.Error,
        String: window.String
      };
      for (const [methodName, fn] of Object.entries(this.config.methods)) {
        if (typeof fn !== "function") {
          throw new Error("cannot create WindowsMessagingTransport, missing the method: " + methodName);
        }
      }
    }
    /**
     * @param {import('../index.js').NotificationMessage} msg
     */
    notify(msg) {
      const data = this.globals.JSONparse(this.globals.JSONstringify(msg.params || {}));
      const notification = WindowsNotification.fromNotification(msg, data);
      this.config.methods.postMessage(notification);
    }
    /**
     * @param {import('../index.js').RequestMessage} msg
     * @param {{signal?: AbortSignal}} opts
     * @return {Promise<any>}
     */
    request(msg, opts = {}) {
      const data = this.globals.JSONparse(this.globals.JSONstringify(msg.params || {}));
      const outgoing = WindowsRequestMessage.fromRequest(msg, data);
      this.config.methods.postMessage(outgoing);
      const comparator = (eventData) => {
        return eventData.featureName === msg.featureName && eventData.context === msg.context && eventData.id === msg.id;
      };
      function isMessageResponse(data2) {
        if ("result" in data2) return true;
        if ("error" in data2) return true;
        return false;
      }
      return new this.globals.Promise((resolve, reject) => {
        try {
          this._subscribe(comparator, opts, (value, unsubscribe) => {
            unsubscribe();
            if (!isMessageResponse(value)) {
              console.warn("unknown response type", value);
              return reject(new this.globals.Error("unknown response"));
            }
            if (value.result) {
              return resolve(value.result);
            }
            const message = this.globals.String(value.error?.message || "unknown error");
            reject(new this.globals.Error(message));
          });
        } catch (e) {
          reject(e);
        }
      });
    }
    /**
     * @param {import('../index.js').Subscription} msg
     * @param {(value: unknown | undefined) => void} callback
     */
    subscribe(msg, callback) {
      const comparator = (eventData) => {
        return eventData.featureName === msg.featureName && eventData.context === msg.context && eventData.subscriptionName === msg.subscriptionName;
      };
      const cb = (eventData) => {
        return callback(eventData.params);
      };
      return this._subscribe(comparator, {}, cb);
    }
    /**
     * @typedef {import('../index.js').MessageResponse | import('../index.js').SubscriptionEvent} Incoming
     */
    /**
     * @param {(eventData: any) => boolean} comparator
     * @param {{signal?: AbortSignal}} options
     * @param {(value: Incoming, unsubscribe: (()=>void)) => void} callback
     * @internal
     */
    _subscribe(comparator, options, callback) {
      if (options?.signal?.aborted) {
        throw new DOMException("Aborted", "AbortError");
      }
      let teardown;
      const idHandler = (event) => {
        if (this.messagingContext.env === "production") {
          if (event.origin !== null && event.origin !== void 0) {
            console.warn("ignoring because evt.origin is not `null` or `undefined`");
            return;
          }
        }
        if (!event.data) {
          console.warn("data absent from message");
          return;
        }
        if (comparator(event.data)) {
          if (!teardown) throw new Error("unreachable");
          callback(event.data, teardown);
        }
      };
      const abortHandler = () => {
        teardown?.();
        throw new DOMException("Aborted", "AbortError");
      };
      this.config.methods.addEventListener("message", idHandler);
      options?.signal?.addEventListener("abort", abortHandler);
      teardown = () => {
        this.config.methods.removeEventListener("message", idHandler);
        options?.signal?.removeEventListener("abort", abortHandler);
      };
      return () => {
        teardown?.();
      };
    }
  };
  var WindowsMessagingConfig = class {
    /**
     * @param {object} params
     * @param {WindowsInteropMethods} params.methods
     * @internal
     */
    constructor(params) {
      this.methods = params.methods;
      this.platform = "windows";
    }
  };
  var WindowsNotification = class {
    /**
     * @param {object} params
     * @param {string} params.Feature
     * @param {string} params.SubFeatureName
     * @param {string} params.Name
     * @param {Record<string, any>} [params.Data]
     * @internal
     */
    constructor(params) {
      this.Feature = params.Feature;
      this.SubFeatureName = params.SubFeatureName;
      this.Name = params.Name;
      this.Data = params.Data;
    }
    /**
     * Helper to convert a {@link NotificationMessage} to a format that Windows can support
     * @param {NotificationMessage} notification
     * @returns {WindowsNotification}
     */
    static fromNotification(notification, data) {
      const output = {
        Data: data,
        Feature: notification.context,
        SubFeatureName: notification.featureName,
        Name: notification.method
      };
      return output;
    }
  };
  var WindowsRequestMessage = class {
    /**
     * @param {object} params
     * @param {string} params.Feature
     * @param {string} params.SubFeatureName
     * @param {string} params.Name
     * @param {Record<string, any>} [params.Data]
     * @param {string} [params.Id]
     * @internal
     */
    constructor(params) {
      this.Feature = params.Feature;
      this.SubFeatureName = params.SubFeatureName;
      this.Name = params.Name;
      this.Data = params.Data;
      this.Id = params.Id;
    }
    /**
     * Helper to convert a {@link RequestMessage} to a format that Windows can support
     * @param {RequestMessage} msg
     * @param {Record<string, any>} data
     * @returns {WindowsRequestMessage}
     */
    static fromRequest(msg, data) {
      const output = {
        Data: data,
        Feature: msg.context,
        SubFeatureName: msg.featureName,
        Name: msg.method,
        Id: msg.id
      };
      return output;
    }
  };

  // ../messaging/schema.js
  function defineOwnField(target, name) {
    const descriptor = (
      /** @type {PropertyDescriptor} */
      {
        __proto__: null,
        value: void 0,
        writable: true,
        enumerable: true,
        configurable: true
      }
    );
    objectDefineProperty(target, name, descriptor);
  }
  var RequestMessage = class {
    /**
     * @param {object} params
     * @param {string} params.context
     * @param {string} params.featureName
     * @param {string} params.method
     * @param {string} params.id
     * @param {Record<string, any>} [params.params]
     * @internal
     */
    constructor(params) {
      defineOwnField(this, "context");
      defineOwnField(this, "featureName");
      defineOwnField(this, "method");
      defineOwnField(this, "id");
      defineOwnField(this, "params");
      this.context = params.context;
      this.featureName = params.featureName;
      this.method = params.method;
      this.id = params.id;
      this.params = params.params;
    }
  };
  var NotificationMessage = class {
    /**
     * @param {object} params
     * @param {string} params.context
     * @param {string} params.featureName
     * @param {string} params.method
     * @param {Record<string, any>} [params.params]
     * @internal
     */
    constructor(params) {
      this.context = params.context;
      this.featureName = params.featureName;
      this.method = params.method;
      this.params = params.params;
    }
  };
  var Subscription = class {
    /**
     * @param {object} params
     * @param {string} params.context
     * @param {string} params.featureName
     * @param {string} params.subscriptionName
     * @internal
     */
    constructor(params) {
      this.context = params.context;
      this.featureName = params.featureName;
      this.subscriptionName = params.subscriptionName;
    }
  };
  function isResponseFor(request, data) {
    if ("result" in data) {
      return data.featureName === request.featureName && data.context === request.context && data.id === request.id;
    }
    if ("error" in data) {
      if ("message" in data.error) {
        return true;
      }
    }
    return false;
  }
  function isSubscriptionEventFor(sub, data) {
    if ("subscriptionName" in data) {
      return data.featureName === sub.featureName && data.context === sub.context && data.subscriptionName === sub.subscriptionName;
    }
    return false;
  }

  // src/navigator-global.js
  function ensureNavigatorDuckDuckGo({ defineProperty: defineProperty2 = objectDefineProperty } = {}) {
    if (navigator.duckduckgo) {
      return navigator.duckduckgo;
    }
    const target = { messageHandlers: {} };
    defineProperty2(Navigator.prototype, "duckduckgo", {
      value: target,
      enumerable: true,
      configurable: false,
      writable: false
    });
    return target;
  }

  // ../messaging/lib/webkit.js
  var WebkitMessagingTransport = class {
    /**
     * @param {WebkitMessagingConfig} config
     * @param {import('../index.js').MessagingContext} messagingContext
     */
    constructor(config, messagingContext) {
      /**
       * Null-prototype cache so a hostile page that pollutes `Object.prototype`
       * cannot supply a callable from there if `capture` ever misses a handler.
       *
       * Uses the `{ __proto__: null }` literal rather than `Object.create(null)`
       * because the latter is a method dispatch through `globalThis.Object`, which
       * page JS could replace before this class field runs if transport
       * construction is deferred (`Messaging` is lazy on `ContentFeature.messaging`).
       * The `__proto__: null` literal is a syntactic construct, not method
       * dispatch, so it always yields a true null-prototype object.
       * @type {Record<string, { handler: any, postMessage: Function }>}
       */
      __publicField(
        this,
        "capturedWebkitHandlers",
        /** @type {any} */
        { __proto__: null }
      );
      this.messagingContext = messagingContext;
      this.config = config;
      this.captureWebkitHandlers(this.config.webkitMessageHandlerNames);
    }
    /**
     * Sends message to the webkit layer (fire and forget)
     * @param {String} handler
     * @param {*} data
     * @returns {*}
     * @throws {MissingHandler}
     * @internal
     */
    wkSend(handler, data = {}) {
      const captured2 = this.capturedWebkitHandlers[handler];
      if (!captured2 || typeof captured2.postMessage !== "function") {
        throw new MissingHandler(`Missing webkit handler: '${handler}'`, handler);
      }
      return ReflectApply(captured2.postMessage, captured2.handler, [data]);
    }
    /**
     * Sends message to the webkit layer and waits for the specified response
     * @param {String} handler
     * @param {import('../index.js').RequestMessage} data
     * @returns {Promise<*>}
     * @internal
     */
    wkSendAndWait(handler, data) {
      try {
        return ReflectApply(promiseThen, this.wkSend(handler, data), [(response) => JSONparse(response || "{}")]);
      } catch (error) {
        return promiseReject(error);
      }
    }
    /**
     * @param {import('../index.js').NotificationMessage} msg
     * @returns {Promise<void>}
     */
    async notify(msg) {
      await this.wkSend(msg.context, msg);
    }
    /**
     * @param {import('../index.js').RequestMessage} msg
     */
    request(msg) {
      return ReflectApply(promiseThen, this.wkSendAndWait(msg.context, msg), [
        (data) => {
          if (isResponseFor(msg, data)) {
            if (data.result) {
              return data.result || {};
            }
            if (data.error) {
              throw new Error2(data.error.message);
            }
          }
          throw new Error2("an unknown error occurred");
        }
      ]);
    }
    /**
     * Capture the `postMessage` method on each webkit messageHandler so the
     * transport can call them later without re-reading `window.webkit.messageHandlers`.
     * Makes the transport resilient to later removal or replacement of
     * `window.webkit.messageHandlers` (e.g. by privacy hardening that nullifies
     * the namespace for site JS to reduce fingerprinting surface).
     *
     * Stores the handler object and its `postMessage` function as a pair so
     * `wkSend` can dispatch via the captured `ReflectApply` rather than calling
     * `.bind()` here. `.bind` is a method on the page-mutable
     * `Function.prototype` — if transport construction is deferred (`Messaging`
     * is lazy on `ContentFeature.messaging`) page JS could replace
     * `Function.prototype.bind` first and have the cache store an attacker-
     * controlled function. Storing the unbound pair sidesteps that.
     *
     * @param {string[]} handlerNames
     */
    captureWebkitHandlers(handlerNames) {
      const handlers = window.webkit.messageHandlers;
      if (!handlers) throw new MissingHandler("window.webkit.messageHandlers was absent", "all");
      for (const webkitMessageHandlerName of handlerNames) {
        const handler = handlers[webkitMessageHandlerName];
        if (typeof handler?.postMessage === "function") {
          this.capturedWebkitHandlers[webkitMessageHandlerName] = {
            handler,
            postMessage: handler.postMessage
          };
        }
      }
    }
    /**
     * @param {import('../index.js').Subscription} msg
     * @param {(value: unknown) => void} callback
     */
    subscribe(msg, callback) {
      const target = ensureNavigatorDuckDuckGo().messageHandlers;
      if (msg.subscriptionName in target) {
        throw new Error2(`A subscription with the name ${msg.subscriptionName} already exists`);
      }
      objectDefineProperty(target, msg.subscriptionName, {
        enumerable: false,
        configurable: true,
        writable: false,
        value: (data) => {
          if (data && isSubscriptionEventFor(msg, data)) {
            return callback(data.params);
          }
          console.warn("Received a message that did not match the subscription", data);
          return void 0;
        }
      });
      return () => {
        ReflectDeleteProperty(target, msg.subscriptionName);
      };
    }
  };
  var WebkitMessagingConfig = class {
    /**
     * @param {object} params
     * @param {string[]} params.webkitMessageHandlerNames
     * @internal
     */
    constructor(params) {
      this.webkitMessageHandlerNames = params.webkitMessageHandlerNames;
    }
  };

  // ../messaging/lib/android.js
  var AndroidMessagingTransport = class {
    /**
     * @param {AndroidMessagingConfig} config
     * @param {MessagingContext} messagingContext
     * @internal
     */
    constructor(config, messagingContext) {
      this.messagingContext = messagingContext;
      this.config = config;
    }
    /**
     * @param {NotificationMessage} msg
     */
    notify(msg) {
      try {
        this.config.sendMessageThrows?.(JSON.stringify(msg));
      } catch (e) {
        console.error(".notify failed", e);
      }
    }
    /**
     * @param {RequestMessage} msg
     * @return {Promise<any>}
     */
    request(msg) {
      return new Promise((resolve, reject) => {
        const unsub = this.config.subscribe(msg.id, handler);
        try {
          this.config.sendMessageThrows?.(JSON.stringify(msg));
        } catch (e) {
          unsub();
          reject(new Error("request failed to send: " + e.message || "unknown error"));
        }
        function handler(data) {
          if (isResponseFor(msg, data)) {
            if (data.result) {
              resolve(data.result || {});
              return unsub();
            }
            if (data.error) {
              reject(new Error(data.error.message));
              return unsub();
            }
            unsub();
            throw new Error("unreachable: must have `result` or `error` key by this point");
          }
        }
      });
    }
    /**
     * @param {Subscription} msg
     * @param {(value: unknown | undefined) => void} callback
     */
    subscribe(msg, callback) {
      const unsub = this.config.subscribe(msg.subscriptionName, (data) => {
        if (isSubscriptionEventFor(msg, data)) {
          callback(data.params || {});
        }
      });
      return () => {
        unsub();
      };
    }
  };
  var AndroidMessagingConfig = class {
    /**
     * @param {object} params
     * @param {Record<string, any>} params.target
     * @param {boolean} params.debug
     * @param {string} params.messageSecret - a secret to ensure that messages are only
     * processed by the correct handler
     * @param {string} params.javascriptInterface - the name of the javascript interface
     * registered on the native side
     * @param {string} params.messageCallback - the name of the callback that the native
     * side will use to send messages back to the javascript side
     */
    constructor(params) {
      /** @type {(json: string, secret: string) => void} */
      __publicField(this, "_capturedHandler");
      this.target = params.target;
      this.debug = params.debug;
      this.javascriptInterface = params.javascriptInterface;
      this.messageSecret = params.messageSecret;
      this.messageCallback = params.messageCallback;
      this.listeners = new globalThis.Map();
      this._captureGlobalHandler();
      this._assignHandlerMethod();
    }
    /**
     * The transport can call this to transmit a JSON payload along with a secret
     * to the native Android handler.
     *
     * Note: This can throw - it's up to the transport to handle the error.
     *
     * @type {(json: string) => void}
     * @throws
     * @internal
     */
    sendMessageThrows(json) {
      this._capturedHandler(json, this.messageSecret);
    }
    /**
     * A subscription on Android is just a named listener. All messages from
     * android -> are delivered through a single function, and this mapping is used
     * to route the messages to the correct listener.
     *
     * Note: Use this to implement request->response by unsubscribing after the first
     * response.
     *
     * @param {string} id
     * @param {(msg: MessageResponse | SubscriptionEvent) => void} callback
     * @returns {() => void}
     * @internal
     */
    subscribe(id, callback) {
      this.listeners.set(id, callback);
      return () => {
        this.listeners.delete(id);
      };
    }
    /**
     * Accept incoming messages and try to deliver it to a registered listener.
     *
     * This code is defensive to prevent any single handler from affecting another if
     * it throws (producer interference).
     *
     * @param {MessageResponse | SubscriptionEvent} payload
     * @internal
     */
    _dispatch(payload) {
      if (!payload) return this._log("no response");
      if ("id" in payload) {
        if (this.listeners.has(payload.id)) {
          this._tryCatch(() => this.listeners.get(payload.id)?.(payload));
        } else {
          this._log("no listeners for ", payload);
        }
      }
      if ("subscriptionName" in payload) {
        if (this.listeners.has(payload.subscriptionName)) {
          this._tryCatch(() => this.listeners.get(payload.subscriptionName)?.(payload));
        } else {
          this._log("no subscription listeners for ", payload);
        }
      }
    }
    /**
     *
     * @param {(...args: any[]) => any} fn
     * @param {string} [context]
     */
    _tryCatch(fn, context = "none") {
      try {
        return fn();
      } catch (e) {
        if (this.debug) {
          console.error("AndroidMessagingConfig error:", context);
          console.error(e);
        }
      }
    }
    /**
     * @param {...any} args
     */
    _log(...args) {
      if (this.debug) {
        console.log("AndroidMessagingConfig", ...args);
      }
    }
    /**
     * Capture the global handler and remove it from the global object.
     */
    _captureGlobalHandler() {
      const { target, javascriptInterface } = this;
      if (Object.prototype.hasOwnProperty.call(target, javascriptInterface)) {
        this._capturedHandler = target[javascriptInterface].process.bind(target[javascriptInterface]);
        delete target[javascriptInterface];
      } else {
        this._capturedHandler = () => {
          this._log("Android messaging interface not available", javascriptInterface);
        };
      }
    }
    /**
     * Assign the incoming handler method to the global object.
     * This is the method that Android will call to deliver messages.
     */
    _assignHandlerMethod() {
      const responseHandler = (providedSecret, response) => {
        if (providedSecret === this.messageSecret) {
          this._dispatch(response);
        }
      };
      Object.defineProperty(this.target, this.messageCallback, {
        value: responseHandler
      });
    }
  };

  // ../messaging/lib/extension.js
  var ExtensionMessagingTransport = class {
    /**
     * @param {ExtensionMessagingConfig} config
     * @param {import('../index.js').MessagingContext} messagingContext
     * @internal
     */
    constructor(config, messagingContext) {
      this.messagingContext = messagingContext;
      this.config = config;
    }
    /**
     * @param {import('../index.js').NotificationMessage} msg
     */
    notify(msg) {
      this.config.postMessage(msg);
    }
    /**
     * @param {import('../index.js').RequestMessage} msg
     * @param {{signal?: AbortSignal}} opts
     * @return {Promise<any>}
     */
    request(msg, { signal } = {}) {
      return new Promise((resolve, reject) => {
        if (signal?.aborted) return reject(new DOMException("Aborted", "AbortError"));
        const off = this.config.onMessage((data) => {
          if (data.id !== msg.id || data.context !== msg.context || data.featureName !== msg.featureName) return;
          cleanup();
          if (data.error) return reject(new Error(String(data.error.message || "unknown error")));
          resolve(data.result);
        });
        const onAbort = () => {
          cleanup();
          reject(new DOMException("Aborted", "AbortError"));
        };
        const onDisconnect = () => {
          cleanup();
          reject(new Error(`${msg.method}: disconnected before a response was received`));
        };
        const port = this.config.postMessage(msg);
        const cleanup = () => {
          off();
          signal?.removeEventListener("abort", onAbort);
          port.onDisconnect.removeListener(onDisconnect);
        };
        port.onDisconnect.addListener(onDisconnect);
        signal?.addEventListener("abort", onAbort);
      });
    }
    /**
     * @param {import('../index.js').Subscription} msg
     * @param {(value: unknown | undefined) => void} callback
     */
    subscribe(msg, callback) {
      return this.config.onMessage((data) => {
        if (data.subscriptionName !== msg.subscriptionName || data.context !== msg.context || data.featureName !== msg.featureName)
          return;
        callback(data.params);
      });
    }
  };
  var ExtensionMessagingConfig = class {
    /**
     * @param {object} params
     * @param {string} params.portName
     * @internal
     */
    constructor(params) {
      /** @type {chrome.runtime.Port?} */
      __publicField(this, "port", null);
      /** @type {Set<(data: any) => void>} */
      __publicField(this, "handlers", /* @__PURE__ */ new Set());
      /** Whether the runtime.onMessage listener is registered. */
      __publicField(this, "listening", false);
      this.platform = "chrome-mv3";
      this.portName = params.portName;
    }
    connect() {
      const port = chrome.runtime.connect({ name: this.portName });
      this.port = port;
      port.onMessage.addListener((msg) => {
        for (const handler of this.handlers) {
          handler(msg);
        }
      });
      port.onDisconnect.addListener(() => {
        if (this.port === port) this.port = null;
      });
      return port;
    }
    /**
     * Post a message, connecting first if there is no open port.
     * @param {any} msg
     * @returns {chrome.runtime.Port} the port the message was posted on
     */
    postMessage(msg) {
      if (this.port) {
        try {
          this.port.postMessage(msg);
          return this.port;
        } catch {
          this.port = null;
        }
      }
      const port = this.connect();
      port.postMessage(msg);
      return port;
    }
    /**
     * @param {(data: any) => void} handler
     * @returns {() => void}
     */
    onMessage(handler) {
      if (!this.listening) {
        this.listening = true;
        chrome.runtime.onMessage.addListener((msg) => {
          if (msg?.subscriptionName) {
            for (const fn of this.handlers) {
              fn(msg);
            }
          }
        });
      }
      this.handlers.add(handler);
      return () => this.handlers.delete(handler);
    }
  };

  // ../messaging/lib/android-adsjs.js
  var AndroidAdsjsMessagingTransport = class {
    /**
     * @param {AndroidAdsjsMessagingConfig} config
     * @param {MessagingContext} messagingContext
     * @internal
     */
    constructor(config, messagingContext) {
      this.messagingContext = messagingContext;
      this.config = config;
    }
    /**
     * @param {NotificationMessage} msg
     */
    notify(msg) {
      try {
        this.config.sendMessageThrows?.(msg);
      } catch (e) {
        console.error(".notify failed", e);
      }
    }
    /**
     * @param {RequestMessage} msg
     * @return {Promise<any>}
     */
    request(msg) {
      return new Promise((resolve, reject) => {
        const unsub = this.config.subscribe(msg.id, handler);
        try {
          this.config.sendMessageThrows?.(msg);
        } catch (e) {
          unsub();
          reject(new Error("request failed to send: " + e.message || "unknown error"));
        }
        function handler(data) {
          if (isResponseFor(msg, data)) {
            if (data.result) {
              resolve(data.result || {});
              return unsub();
            }
            if (data.error) {
              reject(new Error(data.error.message));
              return unsub();
            }
            unsub();
            throw new Error("unreachable: must have `result` or `error` key by this point");
          }
        }
      });
    }
    /**
     * @param {Subscription} msg
     * @param {(value: unknown | undefined) => void} callback
     */
    subscribe(msg, callback) {
      const unsub = this.config.subscribe(msg.subscriptionName, (data) => {
        if (isSubscriptionEventFor(msg, data)) {
          callback(data.params || {});
        }
      });
      return () => {
        unsub();
      };
    }
  };
  var AndroidAdsjsMessagingConfig = class {
    /**
     * @param {object} params
     * @param {Record<string, any>} params.target
     * @param {boolean} params.debug
     * @param {string} params.objectName - the object name for addWebMessageListener
     */
    constructor(params) {
      /** @type {{
       * postMessage: (message: string) => void,
       * addEventListener: (type: string, listener: (event: MessageEvent) => void) => void,
       * } | null} */
      __publicField(this, "_capturedHandler");
      this.target = params.target;
      this.debug = params.debug;
      this.objectName = params.objectName;
      this.listeners = new globalThis.Map();
      this._captureGlobalHandler();
      this._setupEventListener();
    }
    /**
     * The transport can call this to transmit a JSON payload along with a secret
     * to the native Android handler via postMessage.
     *
     * Note: This can throw - it's up to the transport to handle the error.
     *
     * @type {(json: object) => void}
     * @throws
     * @internal
     */
    sendMessageThrows(message) {
      if (!this.objectName) {
        throw new Error("Object name not set for WebMessageListener");
      }
      if (this._capturedHandler && this._capturedHandler.postMessage) {
        this._capturedHandler.postMessage(JSON.stringify(message));
      } else {
        throw new Error("postMessage not available");
      }
    }
    /**
     * A subscription on Android is just a named listener. All messages from
     * android -> are delivered through a single function, and this mapping is used
     * to route the messages to the correct listener.
     *
     * Note: Use this to implement request->response by unsubscribing after the first
     * response.
     *
     * @param {string} id
     * @param {(msg: MessageResponse | SubscriptionEvent) => void} callback
     * @returns {() => void}
     * @internal
     */
    subscribe(id, callback) {
      this.listeners.set(id, callback);
      return () => {
        this.listeners.delete(id);
      };
    }
    /**
     * Accept incoming messages and try to deliver it to a registered listener.
     *
     * This code is defensive to prevent any single handler from affecting another if
     * it throws (producer interference).
     *
     * @param {MessageResponse | SubscriptionEvent} payload
     * @internal
     */
    _dispatch(payload) {
      if (!payload) return this._log("no response");
      if ("id" in payload) {
        if (this.listeners.has(payload.id)) {
          this._tryCatch(() => this.listeners.get(payload.id)?.(payload));
        } else {
          this._log("no listeners for ", payload);
        }
      }
      if ("subscriptionName" in payload) {
        if (this.listeners.has(payload.subscriptionName)) {
          this._tryCatch(() => this.listeners.get(payload.subscriptionName)?.(payload));
        } else {
          this._log("no subscription listeners for ", payload);
        }
      }
    }
    /**
     *
     * @param {(...args: any[]) => any} fn
     * @param {string} [context]
     */
    _tryCatch(fn, context = "none") {
      try {
        return fn();
      } catch (e) {
        if (this.debug) {
          console.error("AndroidAdsjsMessagingConfig error:", context);
          console.error(e);
        }
      }
    }
    /**
     * @param {...any} args
     */
    _log(...args) {
      if (this.debug) {
        console.log("AndroidAdsjsMessagingConfig", ...args);
      }
    }
    /**
     * Capture the global handler and remove it from the global object.
     */
    _captureGlobalHandler() {
      const { target, objectName } = this;
      if (Object.prototype.hasOwnProperty.call(target, objectName)) {
        this._capturedHandler = target[objectName];
        delete target[objectName];
      } else {
        this._capturedHandler = null;
        this._log("Android adsjs messaging interface not available", objectName);
      }
    }
    /**
     * Set up event listener for incoming messages from the captured handler.
     */
    _setupEventListener() {
      if (!this._capturedHandler || !this._capturedHandler.addEventListener) {
        this._log("No event listener support available");
        return;
      }
      this._capturedHandler.addEventListener("message", (event) => {
        try {
          const data = (
            /** @type {MessageEvent} */
            event.data
          );
          if (typeof data === "string") {
            const parsedData = JSON.parse(data);
            this._dispatch(parsedData);
          }
        } catch (e) {
          this._log("Error processing incoming message:", e);
        }
      });
    }
    /**
     * Send an initial ping message to the platform to establish communication.
     * This is a fire-and-forget notification that signals the JavaScript side is ready.
     * Only sends in top context (not in frames) and if the messaging interface is available.
     *
     * @param {MessagingContext} messagingContext
     * @returns {boolean} true if ping was sent, false if in frame or interface not ready
     */
    sendInitialPing(messagingContext) {
      if (isBeingFramed()) {
        this._log("Skipping initial ping - running in frame context");
        return false;
      }
      try {
        const message = new RequestMessage({
          id: "initialPing",
          context: messagingContext.context,
          featureName: "messaging",
          method: "initialPing"
        });
        this.sendMessageThrows(message);
        this._log("Initial ping sent successfully");
        return true;
      } catch (e) {
        this._log("Failed to send initial ping:", e);
        return false;
      }
    }
  };

  // ../messaging/index.js
  var MessagingContext = class {
    /**
     * @param {object} params
     * @param {string} params.context
     * @param {string} params.featureName
     * @param {"production" | "development"} params.env
     * @internal
     */
    constructor(params) {
      this.context = params.context;
      this.featureName = params.featureName;
      this.env = params.env;
    }
  };
  var Messaging = class {
    /**
     * @param {MessagingContext} messagingContext
     * @param {MessagingConfig} config
     */
    constructor(messagingContext, config) {
      this.messagingContext = messagingContext;
      this.transport = getTransport(config, this.messagingContext);
    }
    /**
     * Send a 'fire-and-forget' message.
     *
     * @example
     *
     * ```ts
     * const messaging = new Messaging(config)
     * messaging.notify("foo", {bar: "baz"})
     * ```
     * @param {string} name
     * @param {Record<string, any>} [data]
     */
    notify(name, data = {}) {
      try {
        const message = new NotificationMessage({
          context: this.messagingContext.context,
          featureName: this.messagingContext.featureName,
          method: name,
          params: data
        });
        const maybeAsyncResult = this.transport.notify(message);
        if (isPromiseLike(maybeAsyncResult)) {
          void handleAsyncNotificationResult(maybeAsyncResult, this.messagingContext.env, name, data);
        }
      } catch (e) {
        logNotificationError(this.messagingContext.env, name, data, e);
      }
    }
    /**
     * Send a request and wait for a response
     * @throws {Error}
     *
     * @example
     * ```
     * const messaging = new Messaging(config)
     * const response = await messaging.request("foo", {bar: "baz"})
     * ```
     *
     * @param {string} name
     * @param {Record<string, any>} [data]
     * @return {Promise<any>}
     */
    request(name, data = {}) {
      const id = randomUUID?.() || name + ".response";
      const message = new RequestMessage({
        context: this.messagingContext.context,
        featureName: this.messagingContext.featureName,
        method: name,
        params: data,
        id
      });
      return this.transport.request(message);
    }
    /**
     * @param {string} name
     * @param {(value: unknown) => void} callback
     * @return {() => void}
     */
    subscribe(name, callback) {
      const msg = new Subscription({
        context: this.messagingContext.context,
        featureName: this.messagingContext.featureName,
        subscriptionName: name
      });
      return this.transport.subscribe(msg, callback);
    }
  };
  var TestTransportConfig = class {
    /**
     * @param {MessagingTransport} impl
     */
    constructor(impl) {
      this.impl = impl;
    }
  };
  var TestTransport = class {
    /**
     * @param {TestTransportConfig} config
     * @param {MessagingContext} messagingContext
     */
    constructor(config, messagingContext) {
      this.config = config;
      this.messagingContext = messagingContext;
    }
    notify(msg) {
      return this.config.impl.notify(msg);
    }
    request(msg) {
      return this.config.impl.request(msg);
    }
    subscribe(msg, callback) {
      return this.config.impl.subscribe(msg, callback);
    }
  };
  function getTransport(config, messagingContext) {
    if (config instanceof WebkitMessagingConfig) {
      return new WebkitMessagingTransport(config, messagingContext);
    }
    if (config instanceof WindowsMessagingConfig) {
      return new WindowsMessagingTransport(config, messagingContext);
    }
    if (config instanceof AndroidMessagingConfig) {
      return new AndroidMessagingTransport(config, messagingContext);
    }
    if (config instanceof AndroidAdsjsMessagingConfig) {
      return new AndroidAdsjsMessagingTransport(config, messagingContext);
    }
    if (config instanceof ExtensionMessagingConfig) {
      return new ExtensionMessagingTransport(config, messagingContext);
    }
    if (config instanceof TestTransportConfig) {
      return new TestTransport(config, messagingContext);
    }
    throw new Error("unreachable");
  }
  function isPromiseLike(value) {
    return value !== null && value !== void 0 && typeof /** @type {{then?: unknown}} */
    value.then === "function";
  }
  async function handleAsyncNotificationResult(result, env, name, data) {
    try {
      await result;
    } catch (error) {
      logNotificationError(env, name, data, error);
    }
  }
  function logNotificationError(env, name, data, error) {
    if (env === "development") {
      try {
        console.error("[Messaging] Failed to send notification:", error);
        console.error("[Messaging] Message details:", { name, data });
      } catch {
      }
    }
  }
  var MissingHandler = class extends Error {
    /**
     * @param {string} message
     * @param {string} handlerName
     */
    constructor(message, handlerName) {
      super(message);
      this.handlerName = handlerName;
    }
  };

  // src/sendmessage-transport.js
  var sharedTransport = null;
  function extensionConstructMessagingConfig() {
    return new TestTransportConfig(getSharedMessagingTransport());
  }
  function getSharedMessagingTransport() {
    if (!sharedTransport) {
      sharedTransport = new SendMessageMessagingTransport();
    }
    return sharedTransport;
  }
  var SendMessageMessagingTransport = class {
    constructor() {
      /**
       * Queue of callbacks to be called with messages sent from the Platform.
       * This is used to connect requests with responses and to trigger subscriptions callbacks.
       */
      __publicField(this, "_queue", /* @__PURE__ */ new Set());
      this.globals = {
        window: globalThis,
        globalThis,
        JSONparse: globalThis.JSON.parse,
        JSONstringify: globalThis.JSON.stringify,
        Promise: globalThis.Promise,
        Error: globalThis.Error,
        String: globalThis.String
      };
    }
    /**
     * Callback for update() handler. This connects messages sent from the Platform
     * with callback functions in the _queue.
     * @param {unknown} response
     */
    onResponse(response) {
      this._queue.forEach((subscription) => subscription(response));
    }
    /**
     * @param {import('@duckduckgo/messaging').NotificationMessage} msg
     */
    notify(msg) {
      let params = msg.params;
      if (msg.method === "setYoutubePreviewsEnabled") {
        params = msg.params?.youtubePreviewsEnabled;
      }
      if (msg.method === "updateYouTubeCTLAddedFlag") {
        params = msg.params?.youTubeCTLAddedFlag;
      }
      legacySendMessage(msg.method, params);
    }
    /**
     * @param {import('@duckduckgo/messaging').RequestMessage} req
     * @return {Promise<any>}
     */
    request(req) {
      let comparator = (eventData) => {
        return eventData.responseMessageType === req.method;
      };
      let params = req.params;
      if (req.method === "getYouTubeVideoDetails") {
        comparator = (eventData) => {
          return eventData.responseMessageType === req.method && eventData.response && eventData.response.videoURL === req.params?.videoURL;
        };
        params = req.params?.videoURL;
      }
      legacySendMessage(req.method, params);
      return new this.globals.Promise((resolve) => {
        this._subscribe(comparator, (msgRes, unsubscribe) => {
          unsubscribe();
          return resolve(msgRes.response);
        });
      });
    }
    /**
     * @param {import('@duckduckgo/messaging').Subscription} msg
     * @param {(value: unknown | undefined) => void} callback
     */
    subscribe(msg, callback) {
      const comparator = (eventData) => {
        return eventData.messageType === msg.subscriptionName || eventData.responseMessageType === msg.subscriptionName;
      };
      const cb = (eventData) => {
        return callback(eventData.response);
      };
      return this._subscribe(comparator, cb);
    }
    /**
     * @param {(eventData: any) => boolean} comparator
     * @param {(value: any, unsubscribe: (()=>void)) => void} callback
     * @internal
     */
    _subscribe(comparator, callback) {
      let teardown;
      const idHandler = (event) => {
        if (!event) {
          console.warn("no message available");
          return;
        }
        if (comparator(event)) {
          if (!teardown) throw new this.globals.Error("unreachable");
          callback(event, teardown);
        }
      };
      this._queue.add(idHandler);
      teardown = () => {
        this._queue.delete(idHandler);
      };
      return () => {
        teardown?.();
      };
    }
  };

  // src/trackers.js
  function isTrackerOrigin(trackerLookup, originHostname = getGlobal().document.location.hostname) {
    const parts = originHostname.split(".").reverse();
    let node = trackerLookup;
    for (const sub of parts) {
      const next = node[sub];
      if (next === 1) {
        return true;
      } else if (next) {
        node = next;
      } else {
        return false;
      }
    }
    return false;
  }

  // ../node_modules/immutable-json-patch/lib/esm/typeguards.js
  function isJSONArray(value) {
    return Array.isArray(value);
  }
  function isJSONObject(value) {
    return value !== null && typeof value === "object" && (value.constructor === void 0 || // for example Object.create(null)
    value.constructor.name === "Object");
  }

  // ../node_modules/immutable-json-patch/lib/esm/utils.js
  function isEqual(a2, b2) {
    return JSON.stringify(a2) === JSON.stringify(b2);
  }
  function initial(array) {
    return array.slice(0, array.length - 1);
  }
  function last(array) {
    return array[array.length - 1];
  }
  function isObjectOrArray(value) {
    return typeof value === "object" && value !== null;
  }

  // ../node_modules/immutable-json-patch/lib/esm/immutabilityHelpers.js
  function shallowClone(value) {
    if (isJSONArray(value)) {
      const copy2 = value.slice();
      Object.getOwnPropertySymbols(value).forEach((symbol) => {
        copy2[symbol] = value[symbol];
      });
      return copy2;
    }
    if (isJSONObject(value)) {
      const copy2 = {
        ...value
      };
      Object.getOwnPropertySymbols(value).forEach((symbol) => {
        copy2[symbol] = value[symbol];
      });
      return copy2;
    }
    return value;
  }
  function applyProp(object, key, value) {
    if (object[key] === value) {
      return object;
    }
    const updatedObject = shallowClone(object);
    updatedObject[key] = value;
    return updatedObject;
  }
  function getIn(object, path) {
    let value = object;
    let i = 0;
    while (i < path.length) {
      if (isJSONObject(value)) {
        value = value[path[i]];
      } else if (isJSONArray(value)) {
        value = value[Number.parseInt(path[i], 10)];
      } else {
        value = void 0;
      }
      i++;
    }
    return value;
  }
  function setIn(object, path, value, createPath = false) {
    if (path.length === 0) {
      return value;
    }
    const key = path[0];
    const updatedValue = setIn(object ? object[key] : void 0, path.slice(1), value, createPath);
    if (isJSONObject(object) || isJSONArray(object)) {
      return applyProp(object, key, updatedValue);
    }
    if (createPath) {
      const newObject = IS_INTEGER_REGEX.test(key) ? [] : {};
      newObject[key] = updatedValue;
      return newObject;
    }
    throw new Error("Path does not exist");
  }
  var IS_INTEGER_REGEX = /^\d+$/;
  function updateIn(object, path, transform) {
    if (path.length === 0) {
      return transform(object);
    }
    if (!isObjectOrArray(object)) {
      throw new Error("Path doesn't exist");
    }
    const key = path[0];
    const updatedValue = updateIn(object[key], path.slice(1), transform);
    return applyProp(object, key, updatedValue);
  }
  function deleteIn(object, path) {
    if (path.length === 0) {
      return object;
    }
    if (!isObjectOrArray(object)) {
      throw new Error("Path does not exist");
    }
    if (path.length === 1) {
      const key2 = path[0];
      if (!(key2 in object)) {
        return object;
      }
      const updatedObject = shallowClone(object);
      if (isJSONArray(updatedObject)) {
        updatedObject.splice(Number.parseInt(key2, 10), 1);
      }
      if (isJSONObject(updatedObject)) {
        delete updatedObject[key2];
      }
      return updatedObject;
    }
    const key = path[0];
    const updatedValue = deleteIn(object[key], path.slice(1));
    return applyProp(object, key, updatedValue);
  }
  function insertAt(document2, path, value) {
    const parentPath = path.slice(0, path.length - 1);
    const index = path[path.length - 1];
    return updateIn(document2, parentPath, (items) => {
      if (!Array.isArray(items)) {
        throw new TypeError(`Array expected at path ${JSON.stringify(parentPath)}`);
      }
      const updatedItems = shallowClone(items);
      updatedItems.splice(Number.parseInt(index, 10), 0, value);
      return updatedItems;
    });
  }
  function existsIn(document2, path) {
    if (document2 === void 0) {
      return false;
    }
    if (path.length === 0) {
      return true;
    }
    if (document2 === null) {
      return false;
    }
    return existsIn(document2[path[0]], path.slice(1));
  }

  // ../node_modules/immutable-json-patch/lib/esm/jsonPointer.js
  function parseJSONPointer(pointer) {
    const path = pointer.split("/");
    path.shift();
    return path.map((p) => p.replace(/~1/g, "/").replace(/~0/g, "~"));
  }
  function compileJSONPointer(path) {
    return path.map(compileJSONPointerProp).join("");
  }
  function compileJSONPointerProp(pathProp) {
    return `/${String(pathProp).replace(/~/g, "~0").replace(/\//g, "~1")}`;
  }

  // ../node_modules/immutable-json-patch/lib/esm/immutableJSONPatch.js
  function immutableJSONPatch(document2, operations, options) {
    let updatedDocument = document2;
    for (let i = 0; i < operations.length; i++) {
      validateJSONPatchOperation(operations[i]);
      let operation = operations[i];
      if (options?.before) {
        const result = options.before(updatedDocument, operation);
        if (result !== void 0) {
          if (result.document !== void 0) {
            updatedDocument = result.document;
          }
          if (result.json !== void 0) {
            throw new Error('Deprecation warning: returned object property ".json" has been renamed to ".document"');
          }
          if (result.operation !== void 0) {
            operation = result.operation;
          }
        }
      }
      const previousDocument = updatedDocument;
      const path = parsePath(updatedDocument, operation.path);
      if (operation.op === "add") {
        updatedDocument = add(updatedDocument, path, operation.value);
      } else if (operation.op === "remove") {
        updatedDocument = remove(updatedDocument, path);
      } else if (operation.op === "replace") {
        updatedDocument = replace(updatedDocument, path, operation.value);
      } else if (operation.op === "copy") {
        updatedDocument = copy(updatedDocument, path, parseFrom(operation.from));
      } else if (operation.op === "move") {
        updatedDocument = move(updatedDocument, path, parseFrom(operation.from));
      } else if (operation.op === "test") {
        test(updatedDocument, path, operation.value);
      } else {
        throw new Error(`Unknown JSONPatch operation ${JSON.stringify(operation)}`);
      }
      if (options?.after) {
        const result = options.after(updatedDocument, operation, previousDocument);
        if (result !== void 0) {
          updatedDocument = result;
        }
      }
    }
    return updatedDocument;
  }
  function replace(document2, path, value) {
    return existsIn(document2, path) ? setIn(document2, path, value) : document2;
  }
  function remove(document2, path) {
    return deleteIn(document2, path);
  }
  function add(document2, path, value) {
    if (isArrayItem(document2, path)) {
      return insertAt(document2, path, value);
    }
    return setIn(document2, path, value);
  }
  function copy(document2, path, from) {
    const value = getIn(document2, from);
    if (isArrayItem(document2, path)) {
      return insertAt(document2, path, value);
    }
    return setIn(document2, path, value);
  }
  function move(document2, path, from) {
    const value = getIn(document2, from);
    const removedJson = deleteIn(document2, from);
    return isArrayItem(removedJson, path) ? insertAt(removedJson, path, value) : setIn(removedJson, path, value);
  }
  function test(document2, path, value) {
    if (value === void 0) {
      throw new Error(`Test failed: no value provided (path: "${compileJSONPointer(path)}")`);
    }
    if (!existsIn(document2, path)) {
      throw new Error(`Test failed: path not found (path: "${compileJSONPointer(path)}")`);
    }
    const actualValue = getIn(document2, path);
    if (!isEqual(actualValue, value)) {
      throw new Error(`Test failed, value differs (path: "${compileJSONPointer(path)}")`);
    }
  }
  function isArrayItem(document2, path) {
    if (path.length === 0) {
      return false;
    }
    const parent = getIn(document2, initial(path));
    return Array.isArray(parent);
  }
  function resolvePathIndex(document2, path) {
    if (last(path) !== "-") {
      return path;
    }
    const parentPath = initial(path);
    const parent = getIn(document2, parentPath);
    return parentPath.concat(parent.length);
  }
  function validateJSONPatchOperation(operation) {
    const ops = ["add", "remove", "replace", "copy", "move", "test"];
    if (!ops.includes(operation.op)) {
      throw new Error(`Unknown JSONPatch op ${JSON.stringify(operation.op)}`);
    }
    if (typeof operation.path !== "string") {
      throw new Error(`Required property "path" missing or not a string in operation ${JSON.stringify(operation)}`);
    }
    if (operation.op === "copy" || operation.op === "move") {
      if (typeof operation.from !== "string") {
        throw new Error(`Required property "from" missing or not a string in operation ${JSON.stringify(operation)}`);
      }
    }
  }
  function parsePath(document2, pointer) {
    return resolvePathIndex(document2, parseJSONPointer(pointer));
  }
  function parseFrom(fromPointer) {
    return parseJSONPointer(fromPointer);
  }

  // ../node_modules/urlpattern-polyfill/dist/urlpattern.js
  var Pe = Object.defineProperty;
  var a = (e, t) => Pe(e, "name", { value: t, configurable: true });
  var P = class {
    constructor(t, r, n, c, l, f) {
      __publicField(this, "type", 3);
      __publicField(this, "name", "");
      __publicField(this, "prefix", "");
      __publicField(this, "value", "");
      __publicField(this, "suffix", "");
      __publicField(this, "modifier", 3);
      this.type = t, this.name = r, this.prefix = n, this.value = c, this.suffix = l, this.modifier = f;
    }
    hasCustomName() {
      return this.name !== "" && typeof this.name != "number";
    }
  };
  a(P, "Part");
  var Re = /[$_\p{ID_Start}]/u;
  var Ee = /[$_\u200C\u200D\p{ID_Continue}]/u;
  var v = ".*";
  function Oe(e, t) {
    return (t ? /^[\x00-\xFF]*$/ : /^[\x00-\x7F]*$/).test(e);
  }
  a(Oe, "isASCII");
  function D(e, t = false) {
    let r = [], n = 0;
    for (; n < e.length; ) {
      let c = e[n], l = a(function(f) {
        if (!t) throw new TypeError(f);
        r.push({ type: "INVALID_CHAR", index: n, value: e[n++] });
      }, "ErrorOrInvalid");
      if (c === "*") {
        r.push({ type: "ASTERISK", index: n, value: e[n++] });
        continue;
      }
      if (c === "+" || c === "?") {
        r.push({ type: "OTHER_MODIFIER", index: n, value: e[n++] });
        continue;
      }
      if (c === "\\") {
        r.push({ type: "ESCAPED_CHAR", index: n++, value: e[n++] });
        continue;
      }
      if (c === "{") {
        r.push({ type: "OPEN", index: n, value: e[n++] });
        continue;
      }
      if (c === "}") {
        r.push({ type: "CLOSE", index: n, value: e[n++] });
        continue;
      }
      if (c === ":") {
        let f = "", s = n + 1;
        for (; s < e.length; ) {
          let i = e.substr(s, 1);
          if (s === n + 1 && Re.test(i) || s !== n + 1 && Ee.test(i)) {
            f += e[s++];
            continue;
          }
          break;
        }
        if (!f) {
          l(`Missing parameter name at ${n}`);
          continue;
        }
        r.push({ type: "NAME", index: n, value: f }), n = s;
        continue;
      }
      if (c === "(") {
        let f = 1, s = "", i = n + 1, o = false;
        if (e[i] === "?") {
          l(`Pattern cannot start with "?" at ${i}`);
          continue;
        }
        for (; i < e.length; ) {
          if (!Oe(e[i], false)) {
            l(`Invalid character '${e[i]}' at ${i}.`), o = true;
            break;
          }
          if (e[i] === "\\") {
            s += e[i++] + e[i++];
            continue;
          }
          if (e[i] === ")") {
            if (f--, f === 0) {
              i++;
              break;
            }
          } else if (e[i] === "(" && (f++, e[i + 1] !== "?")) {
            l(`Capturing groups are not allowed at ${i}`), o = true;
            break;
          }
          s += e[i++];
        }
        if (o) continue;
        if (f) {
          l(`Unbalanced pattern at ${n}`);
          continue;
        }
        if (!s) {
          l(`Missing pattern at ${n}`);
          continue;
        }
        r.push({ type: "REGEX", index: n, value: s }), n = i;
        continue;
      }
      r.push({ type: "CHAR", index: n, value: e[n++] });
    }
    return r.push({ type: "END", index: n, value: "" }), r;
  }
  a(D, "lexer");
  function F(e, t = {}) {
    let r = D(e);
    t.delimiter ??= "/#?", t.prefixes ??= "./";
    let n = `[^${x(t.delimiter)}]+?`, c = [], l = 0, f = 0, s = "", i = /* @__PURE__ */ new Set(), o = a((u) => {
      if (f < r.length && r[f].type === u) return r[f++].value;
    }, "tryConsume"), h = a(() => o("OTHER_MODIFIER") ?? o("ASTERISK"), "tryConsumeModifier"), p = a((u) => {
      let d = o(u);
      if (d !== void 0) return d;
      let { type: g, index: y } = r[f];
      throw new TypeError(`Unexpected ${g} at ${y}, expected ${u}`);
    }, "mustConsume"), A = a(() => {
      let u = "", d;
      for (; d = o("CHAR") ?? o("ESCAPED_CHAR"); ) u += d;
      return u;
    }, "consumeText"), xe = a((u) => u, "DefaultEncodePart"), N = t.encodePart || xe, H = "", $ = a((u) => {
      H += u;
    }, "appendToPendingFixedValue"), M = a(() => {
      H.length && (c.push(new P(3, "", "", N(H), "", 3)), H = "");
    }, "maybeAddPartFromPendingFixedValue"), X = a((u, d, g, y, Z) => {
      let m = 3;
      switch (Z) {
        case "?":
          m = 1;
          break;
        case "*":
          m = 0;
          break;
        case "+":
          m = 2;
          break;
      }
      if (!d && !g && m === 3) {
        $(u);
        return;
      }
      if (M(), !d && !g) {
        if (!u) return;
        c.push(new P(3, "", "", N(u), "", m));
        return;
      }
      let S;
      g ? g === "*" ? S = v : S = g : S = n;
      let k = 2;
      S === n ? (k = 1, S = "") : S === v && (k = 0, S = "");
      let E;
      if (d ? E = d : g && (E = l++), i.has(E)) throw new TypeError(`Duplicate name '${E}'.`);
      i.add(E), c.push(new P(k, E, N(u), S, N(y), m));
    }, "addPart");
    for (; f < r.length; ) {
      let u = o("CHAR"), d = o("NAME"), g = o("REGEX");
      if (!d && !g && (g = o("ASTERISK")), d || g) {
        let m = u ?? "";
        t.prefixes.indexOf(m) === -1 && ($(m), m = ""), M();
        let S = h();
        X(m, d, g, "", S);
        continue;
      }
      let y = u ?? o("ESCAPED_CHAR");
      if (y) {
        $(y);
        continue;
      }
      if (o("OPEN")) {
        let m = A(), S = o("NAME"), k = o("REGEX");
        !S && !k && (k = o("ASTERISK"));
        let E = A();
        p("CLOSE");
        let be = h();
        X(m, S, k, E, be);
        continue;
      }
      M(), p("END");
    }
    return c;
  }
  a(F, "parse");
  function x(e) {
    return e.replace(/([.+*?^${}()[\]|/\\])/g, "\\$1");
  }
  a(x, "escapeString");
  function B(e) {
    return e && e.ignoreCase ? "ui" : "u";
  }
  a(B, "flags");
  function q(e, t, r) {
    return W(F(e, r), t, r);
  }
  a(q, "stringToRegexp");
  function T(e) {
    switch (e) {
      case 0:
        return "*";
      case 1:
        return "?";
      case 2:
        return "+";
      case 3:
        return "";
    }
  }
  a(T, "modifierToString");
  function W(e, t, r = {}) {
    r.delimiter ??= "/#?", r.prefixes ??= "./", r.sensitive ??= false, r.strict ??= false, r.end ??= true, r.start ??= true, r.endsWith = "";
    let n = r.start ? "^" : "";
    for (let s of e) {
      if (s.type === 3) {
        s.modifier === 3 ? n += x(s.value) : n += `(?:${x(s.value)})${T(s.modifier)}`;
        continue;
      }
      t && t.push(s.name);
      let i = `[^${x(r.delimiter)}]+?`, o = s.value;
      if (s.type === 1 ? o = i : s.type === 0 && (o = v), !s.prefix.length && !s.suffix.length) {
        s.modifier === 3 || s.modifier === 1 ? n += `(${o})${T(s.modifier)}` : n += `((?:${o})${T(s.modifier)})`;
        continue;
      }
      if (s.modifier === 3 || s.modifier === 1) {
        n += `(?:${x(s.prefix)}(${o})${x(s.suffix)})`, n += T(s.modifier);
        continue;
      }
      n += `(?:${x(s.prefix)}`, n += `((?:${o})(?:`, n += x(s.suffix), n += x(s.prefix), n += `(?:${o}))*)${x(s.suffix)})`, s.modifier === 0 && (n += "?");
    }
    let c = `[${x(r.endsWith)}]|$`, l = `[${x(r.delimiter)}]`;
    if (r.end) return r.strict || (n += `${l}?`), r.endsWith.length ? n += `(?=${c})` : n += "$", new RegExp(n, B(r));
    r.strict || (n += `(?:${l}(?=${c}))?`);
    let f = false;
    if (e.length) {
      let s = e[e.length - 1];
      s.type === 3 && s.modifier === 3 && (f = r.delimiter.indexOf(s) > -1);
    }
    return f || (n += `(?=${l}|${c})`), new RegExp(n, B(r));
  }
  a(W, "partsToRegexp");
  var b = { delimiter: "", prefixes: "", sensitive: true, strict: true };
  var J = { delimiter: ".", prefixes: "", sensitive: true, strict: true };
  var Q = { delimiter: "/", prefixes: "/", sensitive: true, strict: true };
  function ee(e, t) {
    return e.length ? e[0] === "/" ? true : !t || e.length < 2 ? false : (e[0] == "\\" || e[0] == "{") && e[1] == "/" : false;
  }
  a(ee, "isAbsolutePathname");
  function te(e, t) {
    return e.startsWith(t) ? e.substring(t.length, e.length) : e;
  }
  a(te, "maybeStripPrefix");
  function ke(e, t) {
    return e.endsWith(t) ? e.substr(0, e.length - t.length) : e;
  }
  a(ke, "maybeStripSuffix");
  function _(e) {
    return !e || e.length < 2 ? false : e[0] === "[" || (e[0] === "\\" || e[0] === "{") && e[1] === "[";
  }
  a(_, "treatAsIPv6Hostname");
  var re = ["ftp", "file", "http", "https", "ws", "wss"];
  function U(e) {
    if (!e) return true;
    for (let t of re) if (e.test(t)) return true;
    return false;
  }
  a(U, "isSpecialScheme");
  function ne(e, t) {
    if (e = te(e, "#"), t || e === "") return e;
    let r = new URL("https://example.com");
    return r.hash = e, r.hash ? r.hash.substring(1, r.hash.length) : "";
  }
  a(ne, "canonicalizeHash");
  function se(e, t) {
    if (e = te(e, "?"), t || e === "") return e;
    let r = new URL("https://example.com");
    return r.search = e, r.search ? r.search.substring(1, r.search.length) : "";
  }
  a(se, "canonicalizeSearch");
  function ie(e, t) {
    return t || e === "" ? e : _(e) ? K(e) : j(e);
  }
  a(ie, "canonicalizeHostname");
  function ae(e, t) {
    if (t || e === "") return e;
    let r = new URL("https://example.com");
    return r.password = e, r.password;
  }
  a(ae, "canonicalizePassword");
  function oe(e, t) {
    if (t || e === "") return e;
    let r = new URL("https://example.com");
    return r.username = e, r.username;
  }
  a(oe, "canonicalizeUsername");
  function ce(e, t, r) {
    if (r || e === "") return e;
    if (t && !re.includes(t)) return new URL(`${t}:${e}`).pathname;
    let n = e[0] == "/";
    return e = new URL(n ? e : "/-" + e, "https://example.com").pathname, n || (e = e.substring(2, e.length)), e;
  }
  a(ce, "canonicalizePathname");
  function le(e, t, r) {
    return z(t) === e && (e = ""), r || e === "" ? e : G(e);
  }
  a(le, "canonicalizePort");
  function fe(e, t) {
    return e = ke(e, ":"), t || e === "" ? e : w(e);
  }
  a(fe, "canonicalizeProtocol");
  function z(e) {
    switch (e) {
      case "ws":
      case "http":
        return "80";
      case "wws":
      case "https":
        return "443";
      case "ftp":
        return "21";
      default:
        return "";
    }
  }
  a(z, "defaultPortForProtocol");
  function w(e) {
    if (e === "") return e;
    if (/^[-+.A-Za-z0-9]*$/.test(e)) return e.toLowerCase();
    throw new TypeError(`Invalid protocol '${e}'.`);
  }
  a(w, "protocolEncodeCallback");
  function he(e) {
    if (e === "") return e;
    let t = new URL("https://example.com");
    return t.username = e, t.username;
  }
  a(he, "usernameEncodeCallback");
  function ue(e) {
    if (e === "") return e;
    let t = new URL("https://example.com");
    return t.password = e, t.password;
  }
  a(ue, "passwordEncodeCallback");
  function j(e) {
    if (e === "") return e;
    if (/[\t\n\r #%/:<>?@[\]^\\|]/g.test(e)) throw new TypeError(`Invalid hostname '${e}'`);
    let t = new URL("https://example.com");
    return t.hostname = e, t.hostname;
  }
  a(j, "hostnameEncodeCallback");
  function K(e) {
    if (e === "") return e;
    if (/[^0-9a-fA-F[\]:]/g.test(e)) throw new TypeError(`Invalid IPv6 hostname '${e}'`);
    return e.toLowerCase();
  }
  a(K, "ipv6HostnameEncodeCallback");
  function G(e) {
    if (e === "" || /^[0-9]*$/.test(e) && parseInt(e) <= 65535) return e;
    throw new TypeError(`Invalid port '${e}'.`);
  }
  a(G, "portEncodeCallback");
  function de(e) {
    if (e === "") return e;
    let t = new URL("https://example.com");
    return t.pathname = e[0] !== "/" ? "/-" + e : e, e[0] !== "/" ? t.pathname.substring(2, t.pathname.length) : t.pathname;
  }
  a(de, "standardURLPathnameEncodeCallback");
  function pe(e) {
    return e === "" ? e : new URL(`data:${e}`).pathname;
  }
  a(pe, "pathURLPathnameEncodeCallback");
  function ge(e) {
    if (e === "") return e;
    let t = new URL("https://example.com");
    return t.search = e, t.search.substring(1, t.search.length);
  }
  a(ge, "searchEncodeCallback");
  function me(e) {
    if (e === "") return e;
    let t = new URL("https://example.com");
    return t.hash = e, t.hash.substring(1, t.hash.length);
  }
  a(me, "hashEncodeCallback");
  var _i, _n, _t, _e, _s, _l, _o, _d, _p, _g, _C_instances, r_fn, R_fn, b_fn, u_fn, m_fn, a_fn, P_fn, E_fn, S_fn, O_fn, k_fn, x_fn, h_fn, f_fn, T_fn, A_fn, y_fn, w_fn, c_fn, C_fn, _a;
  var C = (_a = class {
    constructor(t) {
      __privateAdd(this, _C_instances);
      __privateAdd(this, _i);
      __privateAdd(this, _n, []);
      __privateAdd(this, _t, {});
      __privateAdd(this, _e, 0);
      __privateAdd(this, _s, 1);
      __privateAdd(this, _l, 0);
      __privateAdd(this, _o, 0);
      __privateAdd(this, _d, 0);
      __privateAdd(this, _p, 0);
      __privateAdd(this, _g, false);
      __privateSet(this, _i, t);
    }
    get result() {
      return __privateGet(this, _t);
    }
    parse() {
      for (__privateSet(this, _n, D(__privateGet(this, _i), true)); __privateGet(this, _e) < __privateGet(this, _n).length; __privateSet(this, _e, __privateGet(this, _e) + __privateGet(this, _s))) {
        if (__privateSet(this, _s, 1), __privateGet(this, _n)[__privateGet(this, _e)].type === "END") {
          if (__privateGet(this, _o) === 0) {
            __privateMethod(this, _C_instances, b_fn).call(this), __privateMethod(this, _C_instances, f_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 9, 1) : __privateMethod(this, _C_instances, h_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 8, 1) : __privateMethod(this, _C_instances, r_fn).call(this, 7, 0);
            continue;
          } else if (__privateGet(this, _o) === 2) {
            __privateMethod(this, _C_instances, u_fn).call(this, 5);
            continue;
          }
          __privateMethod(this, _C_instances, r_fn).call(this, 10, 0);
          break;
        }
        if (__privateGet(this, _d) > 0) if (__privateMethod(this, _C_instances, A_fn).call(this)) __privateSet(this, _d, __privateGet(this, _d) - 1);
        else continue;
        if (__privateMethod(this, _C_instances, T_fn).call(this)) {
          __privateSet(this, _d, __privateGet(this, _d) + 1);
          continue;
        }
        switch (__privateGet(this, _o)) {
          case 0:
            __privateMethod(this, _C_instances, P_fn).call(this) && __privateMethod(this, _C_instances, u_fn).call(this, 1);
            break;
          case 1:
            if (__privateMethod(this, _C_instances, P_fn).call(this)) {
              __privateMethod(this, _C_instances, C_fn).call(this);
              let t = 7, r = 1;
              __privateMethod(this, _C_instances, E_fn).call(this) ? (t = 2, r = 3) : __privateGet(this, _g) && (t = 2), __privateMethod(this, _C_instances, r_fn).call(this, t, r);
            }
            break;
          case 2:
            __privateMethod(this, _C_instances, S_fn).call(this) ? __privateMethod(this, _C_instances, u_fn).call(this, 3) : (__privateMethod(this, _C_instances, x_fn).call(this) || __privateMethod(this, _C_instances, h_fn).call(this) || __privateMethod(this, _C_instances, f_fn).call(this)) && __privateMethod(this, _C_instances, u_fn).call(this, 5);
            break;
          case 3:
            __privateMethod(this, _C_instances, O_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 4, 1) : __privateMethod(this, _C_instances, S_fn).call(this) && __privateMethod(this, _C_instances, r_fn).call(this, 5, 1);
            break;
          case 4:
            __privateMethod(this, _C_instances, S_fn).call(this) && __privateMethod(this, _C_instances, r_fn).call(this, 5, 1);
            break;
          case 5:
            __privateMethod(this, _C_instances, y_fn).call(this) ? __privateSet(this, _p, __privateGet(this, _p) + 1) : __privateMethod(this, _C_instances, w_fn).call(this) && __privateSet(this, _p, __privateGet(this, _p) - 1), __privateMethod(this, _C_instances, k_fn).call(this) && !__privateGet(this, _p) ? __privateMethod(this, _C_instances, r_fn).call(this, 6, 1) : __privateMethod(this, _C_instances, x_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 7, 0) : __privateMethod(this, _C_instances, h_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 8, 1) : __privateMethod(this, _C_instances, f_fn).call(this) && __privateMethod(this, _C_instances, r_fn).call(this, 9, 1);
            break;
          case 6:
            __privateMethod(this, _C_instances, x_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 7, 0) : __privateMethod(this, _C_instances, h_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 8, 1) : __privateMethod(this, _C_instances, f_fn).call(this) && __privateMethod(this, _C_instances, r_fn).call(this, 9, 1);
            break;
          case 7:
            __privateMethod(this, _C_instances, h_fn).call(this) ? __privateMethod(this, _C_instances, r_fn).call(this, 8, 1) : __privateMethod(this, _C_instances, f_fn).call(this) && __privateMethod(this, _C_instances, r_fn).call(this, 9, 1);
            break;
          case 8:
            __privateMethod(this, _C_instances, f_fn).call(this) && __privateMethod(this, _C_instances, r_fn).call(this, 9, 1);
            break;
          case 9:
            break;
          case 10:
            break;
        }
      }
      __privateGet(this, _t).hostname !== void 0 && __privateGet(this, _t).port === void 0 && (__privateGet(this, _t).port = "");
    }
  }, _i = new WeakMap(), _n = new WeakMap(), _t = new WeakMap(), _e = new WeakMap(), _s = new WeakMap(), _l = new WeakMap(), _o = new WeakMap(), _d = new WeakMap(), _p = new WeakMap(), _g = new WeakMap(), _C_instances = new WeakSet(), r_fn = function(t, r) {
    switch (__privateGet(this, _o)) {
      case 0:
        break;
      case 1:
        __privateGet(this, _t).protocol = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 2:
        break;
      case 3:
        __privateGet(this, _t).username = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 4:
        __privateGet(this, _t).password = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 5:
        __privateGet(this, _t).hostname = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 6:
        __privateGet(this, _t).port = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 7:
        __privateGet(this, _t).pathname = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 8:
        __privateGet(this, _t).search = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 9:
        __privateGet(this, _t).hash = __privateMethod(this, _C_instances, c_fn).call(this);
        break;
      case 10:
        break;
    }
    __privateGet(this, _o) !== 0 && t !== 10 && ([1, 2, 3, 4].includes(__privateGet(this, _o)) && [6, 7, 8, 9].includes(t) && (__privateGet(this, _t).hostname ??= ""), [1, 2, 3, 4, 5, 6].includes(__privateGet(this, _o)) && [8, 9].includes(t) && (__privateGet(this, _t).pathname ??= __privateGet(this, _g) ? "/" : ""), [1, 2, 3, 4, 5, 6, 7].includes(__privateGet(this, _o)) && t === 9 && (__privateGet(this, _t).search ??= "")), __privateMethod(this, _C_instances, R_fn).call(this, t, r);
  }, R_fn = function(t, r) {
    __privateSet(this, _o, t), __privateSet(this, _l, __privateGet(this, _e) + r), __privateSet(this, _e, __privateGet(this, _e) + r), __privateSet(this, _s, 0);
  }, b_fn = function() {
    __privateSet(this, _e, __privateGet(this, _l)), __privateSet(this, _s, 0);
  }, u_fn = function(t) {
    __privateMethod(this, _C_instances, b_fn).call(this), __privateSet(this, _o, t);
  }, m_fn = function(t) {
    return t < 0 && (t = __privateGet(this, _n).length - t), t < __privateGet(this, _n).length ? __privateGet(this, _n)[t] : __privateGet(this, _n)[__privateGet(this, _n).length - 1];
  }, a_fn = function(t, r) {
    let n = __privateMethod(this, _C_instances, m_fn).call(this, t);
    return n.value === r && (n.type === "CHAR" || n.type === "ESCAPED_CHAR" || n.type === "INVALID_CHAR");
  }, P_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), ":");
  }, E_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e) + 1, "/") && __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e) + 2, "/");
  }, S_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), "@");
  }, O_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), ":");
  }, k_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), ":");
  }, x_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), "/");
  }, h_fn = function() {
    if (__privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), "?")) return true;
    if (__privateGet(this, _n)[__privateGet(this, _e)].value !== "?") return false;
    let t = __privateMethod(this, _C_instances, m_fn).call(this, __privateGet(this, _e) - 1);
    return t.type !== "NAME" && t.type !== "REGEX" && t.type !== "CLOSE" && t.type !== "ASTERISK";
  }, f_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), "#");
  }, T_fn = function() {
    return __privateGet(this, _n)[__privateGet(this, _e)].type == "OPEN";
  }, A_fn = function() {
    return __privateGet(this, _n)[__privateGet(this, _e)].type == "CLOSE";
  }, y_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), "[");
  }, w_fn = function() {
    return __privateMethod(this, _C_instances, a_fn).call(this, __privateGet(this, _e), "]");
  }, c_fn = function() {
    let t = __privateGet(this, _n)[__privateGet(this, _e)], r = __privateMethod(this, _C_instances, m_fn).call(this, __privateGet(this, _l)).index;
    return __privateGet(this, _i).substring(r, t.index);
  }, C_fn = function() {
    let t = {};
    Object.assign(t, b), t.encodePart = w;
    let r = q(__privateMethod(this, _C_instances, c_fn).call(this), void 0, t);
    __privateSet(this, _g, U(r));
  }, _a);
  a(C, "Parser");
  var V = ["protocol", "username", "password", "hostname", "port", "pathname", "search", "hash"];
  var O = "*";
  function Se(e, t) {
    if (typeof e != "string") throw new TypeError("parameter 1 is not of type 'string'.");
    let r = new URL(e, t);
    return { protocol: r.protocol.substring(0, r.protocol.length - 1), username: r.username, password: r.password, hostname: r.hostname, port: r.port, pathname: r.pathname, search: r.search !== "" ? r.search.substring(1, r.search.length) : void 0, hash: r.hash !== "" ? r.hash.substring(1, r.hash.length) : void 0 };
  }
  a(Se, "extractValues");
  function R(e, t) {
    return t ? I(e) : e;
  }
  a(R, "processBaseURLString");
  function L(e, t, r) {
    let n;
    if (typeof t.baseURL == "string") try {
      n = new URL(t.baseURL), t.protocol === void 0 && (e.protocol = R(n.protocol.substring(0, n.protocol.length - 1), r)), !r && t.protocol === void 0 && t.hostname === void 0 && t.port === void 0 && t.username === void 0 && (e.username = R(n.username, r)), !r && t.protocol === void 0 && t.hostname === void 0 && t.port === void 0 && t.username === void 0 && t.password === void 0 && (e.password = R(n.password, r)), t.protocol === void 0 && t.hostname === void 0 && (e.hostname = R(n.hostname, r)), t.protocol === void 0 && t.hostname === void 0 && t.port === void 0 && (e.port = R(n.port, r)), t.protocol === void 0 && t.hostname === void 0 && t.port === void 0 && t.pathname === void 0 && (e.pathname = R(n.pathname, r)), t.protocol === void 0 && t.hostname === void 0 && t.port === void 0 && t.pathname === void 0 && t.search === void 0 && (e.search = R(n.search.substring(1, n.search.length), r)), t.protocol === void 0 && t.hostname === void 0 && t.port === void 0 && t.pathname === void 0 && t.search === void 0 && t.hash === void 0 && (e.hash = R(n.hash.substring(1, n.hash.length), r));
    } catch {
      throw new TypeError(`invalid baseURL '${t.baseURL}'.`);
    }
    if (typeof t.protocol == "string" && (e.protocol = fe(t.protocol, r)), typeof t.username == "string" && (e.username = oe(t.username, r)), typeof t.password == "string" && (e.password = ae(t.password, r)), typeof t.hostname == "string" && (e.hostname = ie(t.hostname, r)), typeof t.port == "string" && (e.port = le(t.port, e.protocol, r)), typeof t.pathname == "string") {
      if (e.pathname = t.pathname, n && !ee(e.pathname, r)) {
        let c = n.pathname.lastIndexOf("/");
        c >= 0 && (e.pathname = R(n.pathname.substring(0, c + 1), r) + e.pathname);
      }
      e.pathname = ce(e.pathname, e.protocol, r);
    }
    return typeof t.search == "string" && (e.search = se(t.search, r)), typeof t.hash == "string" && (e.hash = ne(t.hash, r)), e;
  }
  a(L, "applyInit");
  function I(e) {
    return e.replace(/([+*?:{}()\\])/g, "\\$1");
  }
  a(I, "escapePatternString");
  function Te(e) {
    return e.replace(/([.+*?^${}()[\]|/\\])/g, "\\$1");
  }
  a(Te, "escapeRegexpString");
  function Ae(e, t) {
    t.delimiter ??= "/#?", t.prefixes ??= "./", t.sensitive ??= false, t.strict ??= false, t.end ??= true, t.start ??= true, t.endsWith = "";
    let r = ".*", n = `[^${Te(t.delimiter)}]+?`, c = /[$_\u200C\u200D\p{ID_Continue}]/u, l = "";
    for (let f = 0; f < e.length; ++f) {
      let s = e[f];
      if (s.type === 3) {
        if (s.modifier === 3) {
          l += I(s.value);
          continue;
        }
        l += `{${I(s.value)}}${T(s.modifier)}`;
        continue;
      }
      let i = s.hasCustomName(), o = !!s.suffix.length || !!s.prefix.length && (s.prefix.length !== 1 || !t.prefixes.includes(s.prefix)), h = f > 0 ? e[f - 1] : null, p = f < e.length - 1 ? e[f + 1] : null;
      if (!o && i && s.type === 1 && s.modifier === 3 && p && !p.prefix.length && !p.suffix.length) if (p.type === 3) {
        let A = p.value.length > 0 ? p.value[0] : "";
        o = c.test(A);
      } else o = !p.hasCustomName();
      if (!o && !s.prefix.length && h && h.type === 3) {
        let A = h.value[h.value.length - 1];
        o = t.prefixes.includes(A);
      }
      o && (l += "{"), l += I(s.prefix), i && (l += `:${s.name}`), s.type === 2 ? l += `(${s.value})` : s.type === 1 ? i || (l += `(${n})`) : s.type === 0 && (!i && (!h || h.type === 3 || h.modifier !== 3 || o || s.prefix !== "") ? l += "*" : l += `(${r})`), s.type === 1 && i && s.suffix.length && c.test(s.suffix[0]) && (l += "\\"), l += I(s.suffix), o && (l += "}"), s.modifier !== 3 && (l += T(s.modifier));
    }
    return l;
  }
  a(Ae, "partsToPattern");
  var _i2, _n2, _t2, _e2, _s2, _l2, _a2;
  var Y = (_a2 = class {
    constructor(t = {}, r, n) {
      __privateAdd(this, _i2);
      __privateAdd(this, _n2, {});
      __privateAdd(this, _t2, {});
      __privateAdd(this, _e2, {});
      __privateAdd(this, _s2, {});
      __privateAdd(this, _l2, false);
      try {
        let c;
        if (typeof r == "string" ? c = r : n = r, typeof t == "string") {
          let i = new C(t);
          if (i.parse(), t = i.result, c === void 0 && typeof t.protocol != "string") throw new TypeError("A base URL must be provided for a relative constructor string.");
          t.baseURL = c;
        } else {
          if (!t || typeof t != "object") throw new TypeError("parameter 1 is not of type 'string' and cannot convert to dictionary.");
          if (c) throw new TypeError("parameter 1 is not of type 'string'.");
        }
        typeof n > "u" && (n = { ignoreCase: false });
        let l = { ignoreCase: n.ignoreCase === true }, f = { pathname: O, protocol: O, username: O, password: O, hostname: O, port: O, search: O, hash: O };
        __privateSet(this, _i2, L(f, t, true)), z(__privateGet(this, _i2).protocol) === __privateGet(this, _i2).port && (__privateGet(this, _i2).port = "");
        let s;
        for (s of V) {
          if (!(s in __privateGet(this, _i2))) continue;
          let i = {}, o = __privateGet(this, _i2)[s];
          switch (__privateGet(this, _t2)[s] = [], s) {
            case "protocol":
              Object.assign(i, b), i.encodePart = w;
              break;
            case "username":
              Object.assign(i, b), i.encodePart = he;
              break;
            case "password":
              Object.assign(i, b), i.encodePart = ue;
              break;
            case "hostname":
              Object.assign(i, J), _(o) ? i.encodePart = K : i.encodePart = j;
              break;
            case "port":
              Object.assign(i, b), i.encodePart = G;
              break;
            case "pathname":
              U(__privateGet(this, _n2).protocol) ? (Object.assign(i, Q, l), i.encodePart = de) : (Object.assign(i, b, l), i.encodePart = pe);
              break;
            case "search":
              Object.assign(i, b, l), i.encodePart = ge;
              break;
            case "hash":
              Object.assign(i, b, l), i.encodePart = me;
              break;
          }
          try {
            __privateGet(this, _s2)[s] = F(o, i), __privateGet(this, _n2)[s] = W(__privateGet(this, _s2)[s], __privateGet(this, _t2)[s], i), __privateGet(this, _e2)[s] = Ae(__privateGet(this, _s2)[s], i), __privateSet(this, _l2, __privateGet(this, _l2) || __privateGet(this, _s2)[s].some((h) => h.type === 2));
          } catch {
            throw new TypeError(`invalid ${s} pattern '${__privateGet(this, _i2)[s]}'.`);
          }
        }
      } catch (c) {
        throw new TypeError(`Failed to construct 'URLPattern': ${c.message}`);
      }
    }
    get [Symbol.toStringTag]() {
      return "URLPattern";
    }
    test(t = {}, r) {
      let n = { pathname: "", protocol: "", username: "", password: "", hostname: "", port: "", search: "", hash: "" };
      if (typeof t != "string" && r) throw new TypeError("parameter 1 is not of type 'string'.");
      if (typeof t > "u") return false;
      try {
        typeof t == "object" ? n = L(n, t, false) : n = L(n, Se(t, r), false);
      } catch {
        return false;
      }
      let c;
      for (c of V) if (!__privateGet(this, _n2)[c].exec(n[c])) return false;
      return true;
    }
    exec(t = {}, r) {
      let n = { pathname: "", protocol: "", username: "", password: "", hostname: "", port: "", search: "", hash: "" };
      if (typeof t != "string" && r) throw new TypeError("parameter 1 is not of type 'string'.");
      if (typeof t > "u") return;
      try {
        typeof t == "object" ? n = L(n, t, false) : n = L(n, Se(t, r), false);
      } catch {
        return null;
      }
      let c = {};
      r ? c.inputs = [t, r] : c.inputs = [t];
      let l;
      for (l of V) {
        let f = __privateGet(this, _n2)[l].exec(n[l]);
        if (!f) return null;
        let s = {};
        for (let [i, o] of __privateGet(this, _t2)[l].entries()) if (typeof o == "string" || typeof o == "number") {
          let h = f[i + 1];
          s[o] = h;
        }
        c[l] = { input: n[l] ?? "", groups: s };
      }
      return c;
    }
    static compareComponent(t, r, n) {
      let c = a((i, o) => {
        for (let h of ["type", "modifier", "prefix", "value", "suffix"]) {
          if (i[h] < o[h]) return -1;
          if (i[h] === o[h]) continue;
          return 1;
        }
        return 0;
      }, "comparePart"), l = new P(3, "", "", "", "", 3), f = new P(0, "", "", "", "", 3), s = a((i, o) => {
        let h = 0;
        for (; h < Math.min(i.length, o.length); ++h) {
          let p = c(i[h], o[h]);
          if (p) return p;
        }
        return i.length === o.length ? 0 : c(i[h] ?? l, o[h] ?? l);
      }, "comparePartList");
      return !__privateGet(r, _e2)[t] && !__privateGet(n, _e2)[t] ? 0 : __privateGet(r, _e2)[t] && !__privateGet(n, _e2)[t] ? s(__privateGet(r, _s2)[t], [f]) : !__privateGet(r, _e2)[t] && __privateGet(n, _e2)[t] ? s([f], __privateGet(n, _s2)[t]) : s(__privateGet(r, _s2)[t], __privateGet(n, _s2)[t]);
    }
    get protocol() {
      return __privateGet(this, _e2).protocol;
    }
    get username() {
      return __privateGet(this, _e2).username;
    }
    get password() {
      return __privateGet(this, _e2).password;
    }
    get hostname() {
      return __privateGet(this, _e2).hostname;
    }
    get port() {
      return __privateGet(this, _e2).port;
    }
    get pathname() {
      return __privateGet(this, _e2).pathname;
    }
    get search() {
      return __privateGet(this, _e2).search;
    }
    get hash() {
      return __privateGet(this, _e2).hash;
    }
    get hasRegExpGroups() {
      return __privateGet(this, _l2);
    }
  }, _i2 = new WeakMap(), _n2 = new WeakMap(), _t2 = new WeakMap(), _e2 = new WeakMap(), _s2 = new WeakMap(), _l2 = new WeakMap(), _a2);
  a(Y, "URLPattern");

  // ../node_modules/urlpattern-polyfill/index.js
  if (!globalThis.URLPattern) {
    globalThis.URLPattern = Y;
  }

  // src/config-feature.js
  var RELEASE_VERSION_PATTERN = /^\d+\.\d+\.\d+$/;
  var _bundledConfig, _args;
  var ConfigFeature = class {
    /**
     * @param {string} name
     * @param {import('./content-scope-features.js').LoadArgs} args
     */
    constructor(name, args) {
      /** @type {import('./utils.js').RemoteConfig | undefined} */
      __privateAdd(this, _bundledConfig);
      /** @type {string} */
      __publicField(this, "name");
      /**
       * @type {{
       *   debug?: boolean,
       *   platform: import('./utils.js').Platform,
       *   desktopModeEnabled?: boolean,
       *   forcedZoomEnabled?: boolean,
       *   featureSettings?: Record<string, unknown>,
       *   assets?: import('./content-feature.js').AssetConfig | undefined,
       *   site: import('./content-feature.js').Site,
       *   messagingConfig?: import('@duckduckgo/messaging').MessagingConfig,
       *   messagingContextName: string,
       *   currentCohorts?: Array<{feature: string, cohort: string, subfeature: string}>,
       *   trackerData?: import('./features/tracker-protection/tracker-resolver.js').TrackerData,
       *   disableScriptSurrogateInjection?: boolean,
       * } | null}
       */
      __privateAdd(this, _args);
      this.name = name;
      const { bundledConfig, site, platform } = args;
      __privateSet(this, _bundledConfig, bundledConfig);
      __privateSet(this, _args, args);
      if (__privateGet(this, _bundledConfig) && __privateGet(this, _args)) {
        const enabledFeatures = computeEnabledFeatures(__privateGet(this, _bundledConfig), site.domain, platform);
        __privateGet(this, _args).featureSettings = parseFeatureSettings(__privateGet(this, _bundledConfig), enabledFeatures);
      }
    }
    /**
     * Call this when the top URL has changed, to recompute the site object.
     * This is used to update the path matching for urlPattern.
     */
    recomputeSiteObject() {
      if (__privateGet(this, _args)) {
        __privateGet(this, _args).site = computeLimitedSiteObject();
      }
    }
    get args() {
      return __privateGet(this, _args);
    }
    set args(args) {
      __privateSet(this, _args, args);
    }
    get featureSettings() {
      return __privateGet(this, _args)?.featureSettings;
    }
    /**
     * Getter for injectName, will be overridden by subclasses (namely ContentFeature)
     * @returns {string | undefined}
     */
    get injectName() {
      return void 0;
    }
    /**
     * Getter for the C-S-S release version, will be overridden by subclasses (namely ContentFeature)
     * @returns {string | null}
     */
    get contentScopeScriptsVersion() {
      return null;
    }
    /**
     * Given a config key, interpret the value as a list of conditionals objects, and return the elements that match the current page
     * Consider in your feature using patchSettings instead as per `getFeatureSetting`.
     * @param {string} featureKeyName
     * @return {ConditionalSettingEntry[]}
     * @protected
     */
    matchConditionalFeatureSetting(featureKeyName) {
      const conditionalChanges = this._getFeatureSettings()?.[featureKeyName] || [];
      return conditionalChanges.filter((rule) => {
        let condition = rule.condition;
        if (condition === void 0 && rule.domain !== void 0) {
          condition = this._domainToConditonBlocks(rule.domain);
        }
        if (condition === void 0) return true;
        return this._matchConditionalBlockOrArray(condition);
      });
    }
    /**
     * Takes a list of domains and returns a list of condition blocks
     * @param {string|string[]} domain
     * @returns {ConditionBlock[]}
     */
    _domainToConditonBlocks(domain) {
      if (Array.isArray(domain)) {
        return domain.map((domain2) => ({ domain: domain2 }));
      } else {
        return [{ domain }];
      }
    }
    /**
     * Takes multiple conditional blocks and returns true if any apply.
     * @param {ConditionBlockOrArray} conditionBlock
     * @returns {boolean}
     */
    _matchConditionalBlockOrArray(conditionBlock) {
      if (Array.isArray(conditionBlock)) {
        return conditionBlock.some((block) => this._matchConditionalBlock(block));
      }
      return this._matchConditionalBlock(conditionBlock);
    }
    /**
     * Takes a conditional block and returns true if it applies.
     * All conditions must be met to return true.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchConditionalBlock(conditionBlock) {
      const conditionChecks = {
        domain: this._matchDomainConditional,
        context: this._matchContextConditional,
        urlPattern: this._matchUrlPatternConditional,
        experiment: this._matchExperimentConditional,
        minSupportedVersion: this._matchMinSupportedVersion,
        maxSupportedVersion: this._matchMaxSupportedVersion,
        minContentScopeScriptsVersion: this._matchMinContentScopeScriptsVersion,
        maxContentScopeScriptsVersion: this._matchMaxContentScopeScriptsVersion,
        injectName: this._matchInjectNameConditional,
        internal: this._matchInternalConditional,
        preview: this._matchPreviewConditional
      };
      for (const key in conditionBlock) {
        if (!conditionChecks[key]) {
          return false;
        } else if (!conditionChecks[key].call(this, conditionBlock)) {
          return false;
        }
      }
      return true;
    }
    /**
     * Takes a condition block and returns true if the current experiment matches the experimentName and cohort.
     * Expects:
     * ```json
     * {
     *   "experiment": {
     *      "experimentName": "experimentName",
     *      "cohort": "cohort-name"
     *    }
     * }
     * ```
     * Where featureName "contentScopeExperiments" has a subfeature "experimentName" and cohort "cohort-name"
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchExperimentConditional(conditionBlock) {
      if (!conditionBlock.experiment) return false;
      const experiment = conditionBlock.experiment;
      if (!experiment.experimentName || !experiment.cohort) return false;
      const currentCohorts = this.args?.currentCohorts;
      if (!currentCohorts) return false;
      return currentCohorts.some((cohort) => {
        return cohort.feature === "contentScopeExperiments" && cohort.subfeature === experiment.experimentName && cohort.cohort === experiment.cohort;
      });
    }
    /**
     * Takes a condition block and returns true if the current context matches the context.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchContextConditional(conditionBlock) {
      if (!conditionBlock.context) return false;
      const isFrame = window.self !== window.top;
      if (conditionBlock.context.frame && isFrame) {
        return true;
      }
      if (conditionBlock.context.top && !isFrame) {
        return true;
      }
      return false;
    }
    /**
     * Takes a condtion block and returns true if the current url matches the urlPattern.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchUrlPatternConditional(conditionBlock) {
      const url = this.args?.site.url;
      if (!url) return false;
      if (typeof conditionBlock.urlPattern === "string") {
        return new Y(conditionBlock.urlPattern, url).test(url);
      }
      const pattern = new Y(conditionBlock.urlPattern);
      return pattern.test(url);
    }
    /**
     * Takes a condition block and returns true if the current domain matches the domain.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchDomainConditional(conditionBlock) {
      if (!conditionBlock.domain) return false;
      const domain = this.args?.site.domain;
      if (!domain) return false;
      if (Array.isArray(conditionBlock.domain)) {
        return false;
      }
      return matchHostname(domain, conditionBlock.domain);
    }
    /**
     * Takes a condition block and returns true if the current inject name matches the injectName.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchInjectNameConditional(conditionBlock) {
      if (!conditionBlock.injectName) return false;
      const currentInjectName = this.injectName;
      if (!currentInjectName) return false;
      return conditionBlock.injectName === currentInjectName;
    }
    /**
     * Takes a condition block and returns true if the internal state matches the condition.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchInternalConditional(conditionBlock) {
      if (conditionBlock.internal === void 0) return false;
      const isInternal = __privateGet(this, _args)?.platform?.internal;
      if (isInternal === void 0) return false;
      return Boolean(conditionBlock.internal) === Boolean(isInternal);
    }
    /**
     * Takes a condition block and returns true if the preview state matches the condition.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchPreviewConditional(conditionBlock) {
      if (conditionBlock.preview === void 0) return false;
      const isPreview = __privateGet(this, _args)?.platform?.preview;
      if (isPreview === void 0) return false;
      return Boolean(conditionBlock.preview) === Boolean(isPreview);
    }
    /**
     * Takes a condition block and returns true if the platform version satisfies the `minSupportedFeature`
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchMinSupportedVersion(conditionBlock) {
      if (!conditionBlock.minSupportedVersion) return false;
      return isSupportedVersion(conditionBlock.minSupportedVersion, __privateGet(this, _args)?.platform?.version);
    }
    /**
     * Takes a condition block and returns true if the platform version satisfies the `maxSupportedFeature`
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchMaxSupportedVersion(conditionBlock) {
      if (!conditionBlock.maxSupportedVersion) return false;
      return isMaxSupportedVersion(conditionBlock.maxSupportedVersion, __privateGet(this, _args)?.platform?.version);
    }
    /**
     * Takes a condition block and returns true if the C-S-S version satisfies the `minContentScopeScriptsVersion`.
     * Unversioned builds count as newer than every release, so they always match.
     * A value not in `major.minor.patch` form never matches.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchMinContentScopeScriptsVersion(conditionBlock) {
      const minVersion = conditionBlock.minContentScopeScriptsVersion;
      if (typeof minVersion !== "string" || !RELEASE_VERSION_PATTERN.test(minVersion)) return false;
      const contentScopeScriptsVersion = this.contentScopeScriptsVersion;
      if (!contentScopeScriptsVersion) return true;
      return isSupportedVersion(minVersion, contentScopeScriptsVersion);
    }
    /**
     * Takes a condition block and returns true if the C-S-S version satisfies the `maxContentScopeScriptsVersion`.
     * Unversioned builds count as newer than every release, so they never match.
     * A value not in `major.minor.patch` form never matches.
     * @param {ConditionBlock} conditionBlock
     * @returns {boolean}
     */
    _matchMaxContentScopeScriptsVersion(conditionBlock) {
      const maxVersion = conditionBlock.maxContentScopeScriptsVersion;
      if (typeof maxVersion !== "string" || !RELEASE_VERSION_PATTERN.test(maxVersion)) return false;
      const contentScopeScriptsVersion = this.contentScopeScriptsVersion;
      if (!contentScopeScriptsVersion) return false;
      return isMaxSupportedVersion(maxVersion, contentScopeScriptsVersion);
    }
    /**
     * Check if a state value is enabled for the current platform.
     * @param {import('./utils.js').FeatureState | undefined} state
     * @returns {boolean}
     */
    _isStateEnabled(state) {
      return isStateEnabled(state, __privateGet(this, _args)?.platform);
    }
    /**
     * Return the settings object for a feature
     * @param {string} [featureName] - The name of the feature to get the settings for; defaults to the name of the feature
     * @returns {any}
     */
    _getFeatureSettings(featureName) {
      const camelFeatureName = featureName || camelcase(this.name);
      return this.featureSettings?.[camelFeatureName];
    }
    /**
     * For simple boolean settings, return true if the setting is 'enabled'
     * For objects, verify the 'state' field is 'enabled'.
     * This allows for future forwards compatibility with more complex settings if required.
     * For example:
     * ```json
     * {
     *    "toggle": "enabled"
     * }
     * ```
     * Could become later (without breaking changes):
     * ```json
     * {
     *   "toggle": {
     *       "state": "enabled",
     *       "someOtherKey": 1
     *   }
     * }
     * ```
     * State values can be: 'enabled', 'disabled', 'internal', or 'preview'.
     * 'internal' and 'preview' are enabled based on platform flags.
     * This also supports domain overrides as per `getFeatureSetting`.
     * @param {string} featureKeyName
     * @param {import('./utils.js').FeatureState} [defaultState]
     * @param {string} [featureName]
     * @returns {boolean}
     */
    getFeatureSettingEnabled(featureKeyName, defaultState, featureName) {
      const result = this.getFeatureSetting(featureKeyName, featureName) || defaultState;
      if (typeof result === "object") {
        return this._isStateEnabled(result.state);
      }
      return this._isStateEnabled(result);
    }
    /**
     * Return a specific setting from the feature settings
     * If the "settings" key within the config has a "conditionalChanges" key, it will be used to override the settings.
     * This uses JSONPatch to apply the patches to settings before getting the setting value.
     * For example.com getFeatureSettings('val') will return 1:
     * ```json
     *  {
     *      "settings": {
     *         "conditionalChanges": [
     *             {
     *                "domain": "example.com",
     *                "patchSettings": [
     *                    { "op": "replace", "path": "/val", "value": 1 }
     *                ]
     *             }
     *         ]
     *      }
     *  }
     * ```
     * "domain" can either be a string or an array of strings.
     * Additionally we support urlPattern for more complex matching.
     * For example.com getFeatureSettings('val') will return 1:
     * ```json
     * {
     *    "settings": {
     *       "conditionalChanges": [
     *          {
     *            "condition": {
     *                "urlPattern": "https://example.com/*",
     *            },
     *            "patchSettings": [
     *                { "op": "replace", "path": "/val", "value": 1 }
     *            ]
     *          }
     *       ]
     *   }
     * }
     * ```
     * We also support multiple conditions:
     * ```json
     * {
     *    "settings": {
     *       "conditionalChanges": [
     *          {
     *            "condition": [
     *                {
     *                    "urlPattern": "https://example.com/*",
     *                },
     *                {
     *                    "urlPattern": "https://other.com/path/something",
     *                },
     *            ],
     *            "patchSettings": [
     *                { "op": "replace", "path": "/val", "value": 1 }
     *            ]
     *          }
     *       ]
     *   }
     * }
     * ```
     *
     * For boolean states you should consider using getFeatureSettingEnabled.
     * @param {string} featureKeyName
     * @param {string} [featureName]
     * @returns {any}
     */
    getFeatureSetting(featureKeyName, featureName) {
      let result = this._getFeatureSettings(featureName);
      if (featureKeyName in ["domains", "conditionalChanges"]) {
        throw new Error(`${featureKeyName} is a reserved feature setting key name`);
      }
      let conditionalMatches = [];
      if (result?.conditionalChanges) {
        conditionalMatches = this.matchConditionalFeatureSetting("conditionalChanges");
      } else {
        conditionalMatches = this.matchConditionalFeatureSetting("domains");
      }
      for (const match of conditionalMatches) {
        if (match.patchSettings === void 0) {
          continue;
        }
        try {
          result = immutableJSONPatch(result, match.patchSettings);
        } catch (e) {
          console.error("Error applying patch settings", e);
        }
      }
      return result?.[featureKeyName];
    }
    /**
     * @returns {import('./utils.js').RemoteConfig | undefined}
     **/
    get bundledConfig() {
      return __privateGet(this, _bundledConfig);
    }
  };
  _bundledConfig = new WeakMap();
  _args = new WeakMap();

  // src/content-feature.js
  function createDeferred() {
    let res;
    const promise = new Promise((resolve) => {
      res = resolve;
    });
    return { promise, resolve: res };
  }
  var CallFeatureMethodError = class extends Error {
    /**
     * @param {string} message
     */
    constructor(message) {
      super(message);
      Object.setPrototypeOf(this, new.target.prototype);
      this.name = new.target.name;
    }
  };
  var _messaging, _isDebugFlagSet, _importConfig, _features, _ready;
  var ContentFeature = class extends ConfigFeature {
    /**
     * @param {string} featureName
     * @param {*} importConfig
     * @param {Partial<FeatureMap>} features
     * @param {*} args
     */
    constructor(featureName, importConfig, features, args) {
      super(featureName, args);
      /** @type {import('../../messaging').Messaging | undefined} */
      // eslint-disable-next-line no-unused-private-class-members
      __privateAdd(this, _messaging);
      /** @type {boolean} */
      __privateAdd(this, _isDebugFlagSet, false);
      /**
       * Set this to true if you wish to listen to top level URL changes for config matching.
       * @type {boolean}
       */
      __publicField(this, "listenForUrlChanges", false);
      /**
       * Set this to true if you wish to get update calls (legacy).
       * @type {boolean}
       */
      __publicField(this, "listenForUpdateChanges", false);
      /**
       * Set this to true if you wish to receive configuration updates from initial ping responses (Android only).
       * @type {boolean}
       */
      __publicField(this, "listenForConfigUpdates", false);
      /** @type {ImportMeta} */
      __privateAdd(this, _importConfig);
      /**
       * @type {Partial<FeatureMap>}
       */
      __privateAdd(this, _features);
      /** @type {ReturnType<typeof createDeferred>} */
      __privateAdd(this, _ready);
      /**
       * @template {string} K
       * @typedef {K[] & {__brand: 'exposeMethods'}} ExposeMethods
       */
      /**
       * Methods that are exposed for inter-feature communication.
       *
       * Use `this._declareExposeMethods([...names])` to declare which methods are exposed.
       *
       * @type {ExposeMethods<string> | undefined}
       */
      __publicField(this, "_exposedMethods");
      this.setArgs(this.args);
      this.monitor = new PerformanceMonitor();
      __privateSet(this, _features, features);
      __privateSet(this, _importConfig, importConfig);
      __privateSet(this, _ready, createDeferred());
    }
    get isDebug() {
      return this.args?.debug || false;
    }
    get shouldLog() {
      return this.isDebug;
    }
    /**
     * Returns a promise that resolves when the feature has been initialised with `init`.
     *
     * @returns {Promise<ReadyStatus>}
     */
    get _ready() {
      return __privateGet(this, _ready).promise;
    }
    /**
     * Logging utility for this feature (Stolen some inspo from DuckPlayer logger, will unify in the future)
     */
    get log() {
      const shouldLog = this.shouldLog;
      const prefix = `${this.name.padEnd(20, " ")} |`;
      return {
        // These are getters to have the call site be the reported line number.
        get info() {
          if (!shouldLog) {
            return () => {
            };
          }
          return consoleLog.bind(console, prefix);
        },
        get warn() {
          if (!shouldLog) {
            return () => {
            };
          }
          return consoleWarn.bind(console, prefix);
        },
        get error() {
          if (!shouldLog) {
            return () => {
            };
          }
          return consoleError.bind(console, prefix);
        }
      };
    }
    get desktopModeEnabled() {
      return this.args?.desktopModeEnabled || false;
    }
    get forcedZoomEnabled() {
      return this.args?.forcedZoomEnabled || false;
    }
    /**
     * @param {import('./utils').Platform} platform
     */
    set platform(platform) {
      this._platform = platform;
    }
    get platform() {
      return this._platform;
    }
    /**
     * @type {AssetConfig | undefined}
     */
    get assetConfig() {
      return this.args?.assets;
    }
    /**
     * @returns {import('./trackers.js').TrackerNode | {}}
     **/
    get trackerLookup() {
      return __privateGet(this, _importConfig).trackerLookup || {};
    }
    /**
     * @returns {ImportMeta['injectName']}
     */
    get injectName() {
      return __privateGet(this, _importConfig).injectName;
    }
    /**
     * @returns {string | null}
     */
    get contentScopeScriptsVersion() {
      return __privateGet(this, _importConfig).contentScopeScriptsVersion ?? null;
    }
    /**
     * @returns {boolean}
     */
    get documentOriginIsTracker() {
      return isTrackerOrigin(this.trackerLookup);
    }
    /**
     * Declares which methods may be called on the feature instance from other features.
     *
     * @template {keyof typeof this} K
     * @param {K[]} methods
     * @returns {ExposeMethods<K>}
     */
    _declareExposedMethods(methods) {
      for (const method of methods) {
        if (typeof this[method] !== "function") {
          throw new Error(`'${method.toString()}' is not a method of feature '${this.name}'`);
        }
      }
      return methods;
    }
    /**
     * Run an exposed method of another feature.
     *
     * Waits for the feature to be initialized before calling the method.
     *
     * `args` are the arguments to pass to the feature method.
     *
     * NOTE: be aware of potential circular dependencies. Check that the feature
     * you are calling is not calling you back.
     *
     * @template {keyof FeatureMap} FeatureName
     * @template {FeatureMap[FeatureName]} Feature
     * @template {keyof Feature & (Feature['_exposedMethods'] extends ExposeMethods<infer K> ? K : never)} MethodName
     * @param {FeatureName} featureName
     * @param {MethodName} methodName
     * @param {Feature[MethodName] extends (...args: infer Args) => any ? Args : never} args
     * @returns {Promise<ReturnType<Feature[MethodName]> | CallFeatureMethodError>}
     */
    async callFeatureMethod(featureName, methodName, ...args) {
      const feature = __privateGet(this, _features)[featureName];
      if (!feature) return new CallFeatureMethodError(`Feature not found: '${featureName}'`);
      if (!(feature._exposedMethods !== void 0 && feature._exposedMethods.some((mn) => mn === methodName)))
        return new CallFeatureMethodError(`'${methodName}' is not exposed by feature '${featureName}'`);
      const method = (
        /** @type {Feature} */
        feature[methodName]
      );
      if (!method) return new CallFeatureMethodError(`'${methodName}' not found in feature '${featureName}'`);
      if (!(method instanceof Function))
        return new CallFeatureMethodError(`'${methodName}' is not a function in feature '${featureName}'`);
      const isReady = await feature._ready;
      if (isReady.status === "skipped") {
        return new CallFeatureMethodError(`Initialisation of feature '${featureName}' was skipped: ${isReady.reason}`);
      }
      if (isReady.status === "error") {
        return new CallFeatureMethodError(`Initialisation of feature '${featureName}' failed: ${isReady.error}`);
      }
      return method.call(feature, ...args);
    }
    /**
     * @deprecated as we should make this internal to the class and not used externally
     * @return {MessagingContext}
     */
    _createMessagingContext() {
      if (!this.args) throw new Error("messaging requires args to be set");
      return new MessagingContext({
        context: this.args.messagingContextName,
        env: this.isDebug ? "development" : "production",
        featureName: this.name
      });
    }
    /**
     * Lazily create a messaging instance for the given Platform + feature combo
     *
     * @return {import('@duckduckgo/messaging').Messaging}
     */
    get messaging() {
      if (this._messaging) return this._messaging;
      const messagingContext = this._createMessagingContext();
      let messagingConfig = this.args?.messagingConfig;
      if (!messagingConfig) {
        if (this.platform?.name !== "extension") throw new Error("Only extension messaging supported, all others should be passed in");
        messagingConfig = extensionConstructMessagingConfig();
      }
      this._messaging = new Messaging(messagingContext, messagingConfig);
      return this._messaging;
    }
    /**
     * Get the value of a config setting.
     * If the value is not set, return the default value.
     * If the value is not an object, return the value.
     * If the value is an object, check its type property.
     * @param {string} attrName
     * @param {unknown} defaultValue - The default value to use if the config setting is not set
     * @returns The value of the config setting or the default value
     */
    getFeatureAttr(attrName, defaultValue) {
      const configSetting = this.getFeatureSetting(attrName);
      return processAttr(configSetting, defaultValue);
    }
    /**
     * @param {unknown} [_args]
     */
    init(_args2) {
    }
    /**
     * @param {object} args
     */
    async callInit(args) {
      const mark = this.monitor.mark(this.name + "CallInit");
      try {
        this.setArgs(args);
        await this.init(this.args);
        __privateGet(this, _ready).resolve({ status: "ready" });
      } catch (error) {
        __privateGet(this, _ready).resolve({ status: "error", error: String(error) });
        throw error;
      } finally {
        mark.end();
        this.measure();
      }
    }
    /**
     * Mark this feature as skipped (not initialized).
     *
     * This allows inter-feature communication to fail fast instead of hanging indefinitely.
     *
     * @param {string} reason - The reason the feature was skipped
     */
    markFeatureAsSkipped(reason) {
      __privateGet(this, _ready).resolve({ status: "skipped", reason });
    }
    /**
     * @param {any} args
     */
    setArgs(args) {
      this.args = args;
      this.platform = args.platform;
    }
    /**
     * @param {unknown} [_args]
     */
    load(_args2) {
    }
    /**
     * This is a wrapper around `this.messaging.notify` that applies the
     * auto-generated types from the `src/types` folder. It's used
     * to provide per-feature type information based on the schemas
     * in `src/messages`
     *
     * @type {import("@duckduckgo/messaging").Messaging['notify']}
     */
    notify(...args) {
      const [name, params] = args;
      this.messaging.notify(name, params);
    }
    /**
     * This is a wrapper around `this.messaging.request` that applies the
     * auto-generated types from the `src/types` folder. It's used
     * to provide per-feature type information based on the schemas
     * in `src/messages`
     *
     * @type {import("@duckduckgo/messaging").Messaging['request']}
     */
    request(...args) {
      const [name, params] = args;
      return this.messaging.request(name, params);
    }
    /**
     * This is a wrapper around `this.messaging.subscribe` that applies the
     * auto-generated types from the `src/types` folder. It's used
     * to provide per-feature type information based on the schemas
     * in `src/messages`
     *
     * @type {import("@duckduckgo/messaging").Messaging['subscribe']}
     */
    subscribe(...args) {
      const [name, cb] = args;
      return this.messaging.subscribe(name, cb);
    }
    /**
     * Load the feature. A throw from `load` is caught, so the features after this one still load.
     *
     * @returns {boolean} whether `load` returned without throwing
     */
    callLoad() {
      const mark = this.monitor.mark(this.name + "CallLoad");
      try {
        this.load(this.args);
        return true;
      } catch (error) {
        this.log.error("load failed:", error);
        return false;
      } finally {
        mark.end();
      }
    }
    measure() {
      if (this.isDebug) {
        this.monitor.measureAll();
      }
    }
    /**
     * @deprecated - use messaging instead.
     */
    update() {
    }
    /**
     * Called when user preferences are merged from initial ping response. (Android only)
     * Override this method in your feature to handle user preference updates.
     * This only happens once during initialization when the platform responds with user-specific settings.
     * @param {object} _updatedConfig - The configuration with merged user preferences
     */
    onUserPreferencesMerged(_updatedConfig) {
    }
    /**
     * Register a flag that will be added to page breakage reports
     */
    addDebugFlag() {
      if (__privateGet(this, _isDebugFlagSet)) return;
      __privateSet(this, _isDebugFlagSet, true);
      try {
        this.messaging?.notify("addDebugFlag", {
          flag: this.name
        });
      } catch (_e3) {
      }
    }
    /**
     * Define a property descriptor with debug flags.
     * Mainly used for defining new properties. For overriding existing properties, consider using wrapProperty(), wrapMethod() and wrapConstructor().
     * @param {object} object - object whose property we are wrapping (most commonly a prototype, e.g. globalThis.BatteryManager.prototype)
     * @param {string | symbol} propertyName
     * @param {import('./wrapper-utils').StrictPropertyDescriptor} descriptor - requires all descriptor options to be defined because we can't validate correctness based on TS types
     */
    defineProperty(object, propertyName, descriptor) {
      const addDebugFlag = this.addDebugFlag.bind(this);
      const wrapWithDebugFlag = (fn) => {
        const wrapper = new Proxy2(fn, {
          apply(_2, thisArg, argumentsList) {
            addDebugFlag();
            return Reflect2.apply(fn, thisArg, argumentsList);
          }
        });
        return (
          /** @type {F} */
          wrapToString(wrapper, fn)
        );
      };
      if ("value" in descriptor && typeof descriptor.value === "function") {
        descriptor.value = wrapWithDebugFlag(descriptor.value);
      }
      if ("get" in descriptor && typeof descriptor.get === "function") {
        descriptor.get = wrapWithDebugFlag(descriptor.get);
      }
      if ("set" in descriptor && typeof descriptor.set === "function") {
        descriptor.set = wrapWithDebugFlag(descriptor.set);
      }
      return defineProperty(object, propertyName, descriptor);
    }
    /**
     * Wrap a `get`/`set` or `value` property descriptor. Only for data properties. For methods, use wrapMethod(). For constructors, use wrapConstructor().
     * @param {object} object - object whose property we are wrapping (most commonly a prototype, e.g. globalThis.Screen.prototype)
     * @param {string} propertyName
     * @param {Partial<PropertyDescriptor>} descriptor
     * @returns {PropertyDescriptor|undefined} original property descriptor, or undefined if it's not found
     */
    wrapProperty(object, propertyName, descriptor) {
      return wrapProperty(object, propertyName, descriptor, this.defineProperty.bind(this));
    }
    /**
     * Wrap a method descriptor. Only for function properties. For data properties, use wrapProperty(). For constructors, use wrapConstructor().
     * The replacement keeps the original `toString`, `name`, and `length`.
     * @param {object} object - object whose property we are wrapping (most commonly a prototype, e.g. globalThis.Bluetooth.prototype)
     * @param {string} propertyName
     * @param {(originalFn: any, ...args: any[]) => any } wrapperFn - wrapper function receives the original function as the first argument
     * @returns {PropertyDescriptor|undefined} original property descriptor, or undefined if it's not found
     */
    wrapMethod(object, propertyName, wrapperFn) {
      return wrapMethod(object, propertyName, wrapperFn, this.defineProperty.bind(this));
    }
    /**
     * @template {keyof typeof globalThis} StandardInterfaceName
     * @param {StandardInterfaceName} interfaceName - the name of the interface to shim (must be some known standard API, e.g. 'MediaSession')
     * @param {typeof globalThis[StandardInterfaceName]} ImplClass - the class to use as the shim implementation
     * @param {import('./wrapper-utils').DefineInterfaceOptions} options
     */
    shimInterface(interfaceName, ImplClass, options) {
      return shimInterface(interfaceName, ImplClass, options, this.defineProperty.bind(this), this.injectName);
    }
    /**
     * Define a missing standard property on a global (prototype) object. Only for data properties.
     * For constructors, use shimInterface().
     * Most of the time, you'd want to call shimInterface() first to shim the class itself (MediaSession), and then shimProperty() for the global singleton instance (Navigator.prototype.mediaSession).
     * @template {object} Base
     * @template {keyof Base & string} K
     * @param {Base} instanceHost - object whose property we are shimming (most commonly a prototype object, e.g. Navigator.prototype)
     * @param {K} instanceProp - name of the property to shim (e.g. 'mediaSession')
     * @param {Base[K]} implInstance - instance to use as the shim (e.g. new MyMediaSession())
     * @param {boolean} [readOnly] - whether the property should be read-only (default: false)
     */
    shimProperty(instanceHost, instanceProp, implInstance, readOnly = false) {
      return shimProperty(instanceHost, instanceProp, implInstance, readOnly, this.defineProperty.bind(this), this.injectName);
    }
  };
  _messaging = new WeakMap();
  _isDebugFlagSet = new WeakMap();
  _importConfig = new WeakMap();
  _features = new WeakMap();
  _ready = new WeakMap();

  // src/features/detector-perf.js
  var DEFAULT_SINGLE_RUN_THRESHOLDS_MS = [8, 16, 50, 150];
  var DEFAULT_TOTAL_PER_PAGE_THRESHOLDS_MS = [50, 100, 250];
  var DEFAULT_COMBINED_THRESHOLDS_MS = [100, 250, 500];
  var DEFAULT_MAX_SEVERE_PER_PAGE = 10;
  var DEFAULT_BREAKAGE_REPORT_MAX_DETECTORS = 5;
  var DEFAULT_BREAKAGE_REPORT_MIN_TOTAL_MS = 8;
  var NAME_PATTERN = /^[a-zA-Z0-9]+(?:[._-][a-zA-Z0-9]+)*$/;
  var EVENT_PREFIX = "detectorPerf";
  var SEVERE_EVENT_TYPE = `${EVENT_PREFIX}_severe`;
  var DEBUG_STATS_EVENT_TYPE = `${EVENT_PREFIX}DebugStats`;
  function parseThresholds(value, fallback) {
    if (!Array.isArray(value)) return fallback;
    const edges = value.filter((edge) => typeof edge === "number" && Number.isFinite(edge) && edge > 0);
    if (edges.length === 0) return fallback;
    return [...new Set2(edges)].sort((a2, b2) => a2 - b2);
  }
  function roundMs(ms) {
    return Math.round(ms * 10) / 10;
  }
  var _active, _detectors, _detectorsDetailed, _combinedTotalMs, _emitted, _singleRunThresholdsMs, _totalPerPageThresholdsMs, _combinedThresholdsMs, _singleRunSevereThresholdMs, _totalPerPageSevereThresholdMs, _combinedSevereThresholdMs, _detectorOverrides, _severeCount, _maxSeverePerPage, _breakageReportMaxDetectors, _breakageReportMinTotalMs, _severeDebugLog;
  var DetectorPerf = class extends ContentFeature {
    constructor() {
      super(...arguments);
      __publicField(this, "_exposedMethods", this._declareExposedMethods(["record", "getStats", "getBreakageReportStats"]));
      /**
       * `detectorPerf` is bundled as a platform-specific dependency so it remains
       * available when protections are disabled, but loading it must not bypass
       * remote-config gating. Enabled feature settings are copied into
       * `featureSettings`; an absent/disabled feature has no own entry.
       */
      __privateAdd(this, _active, false);
      /** @type {Map<string, DetectorStats>} */
      __privateAdd(this, _detectors, new Map2());
      /**
       * Per-page stats keyed by exact attribution (the `detail` config ID when
       * present, the group otherwise). Never feeds periodic events — only the
       * breakage-report payload, where exact IDs are wanted.
       * @type {Map<string, DetectorStats>}
       */
      __privateAdd(this, _detectorsDetailed, new Map2());
      /** Total ms across all recorded detectors in this frame. */
      __privateAdd(this, _combinedTotalMs, 0);
      /** Event types already emitted in this frame (at-most-once guard). */
      /** @type {Set<string>} */
      __privateAdd(this, _emitted, new Set2());
      /** @type {number[]} */
      __privateAdd(this, _singleRunThresholdsMs, DEFAULT_SINGLE_RUN_THRESHOLDS_MS);
      /** @type {number[]} */
      __privateAdd(this, _totalPerPageThresholdsMs, DEFAULT_TOTAL_PER_PAGE_THRESHOLDS_MS);
      /** @type {number[]} */
      __privateAdd(this, _combinedThresholdsMs, DEFAULT_COMBINED_THRESHOLDS_MS);
      /** @type {number | undefined} */
      __privateAdd(this, _singleRunSevereThresholdMs);
      /** @type {number | undefined} */
      __privateAdd(this, _totalPerPageSevereThresholdMs);
      /** @type {number | undefined} */
      __privateAdd(this, _combinedSevereThresholdMs);
      /** @type {Record<string, Partial<DetectorThresholds>>} */
      __privateAdd(this, _detectorOverrides, {});
      /** Severe emissions so far in this frame. */
      __privateAdd(this, _severeCount, 0);
      /** @type {number} */
      __privateAdd(this, _maxSeverePerPage, DEFAULT_MAX_SEVERE_PER_PAGE);
      /** @type {number} */
      __privateAdd(this, _breakageReportMaxDetectors, DEFAULT_BREAKAGE_REPORT_MAX_DETECTORS);
      /** @type {number} */
      __privateAdd(this, _breakageReportMinTotalMs, DEFAULT_BREAKAGE_REPORT_MIN_TOTAL_MS);
      /**
       * Severe emissions in this frame, kept only under the debug flag for the
       * debug stats broadcast. Empty in production.
       * @type {Array<{ kind: SevereKind, detector: string, thresholdMs: number }>}
       */
      __privateAdd(this, _severeDebugLog, []);
    }
    init() {
      if (!hasOwnProperty.call(this.featureSettings ?? {}, this.name)) return;
      __privateSet(this, _active, true);
      this._readThresholdSettings();
      this._readBreakageReportSettings();
      if (window.self === window.top) {
        this._emit(`${EVENT_PREFIX}_measured`);
      }
      this._debugBroadcast(null);
    }
    _readThresholdSettings() {
      const defaults = this.getFeatureSetting("defaults");
      if (defaults && typeof defaults === "object") {
        const defaultSettings = (
          /** @type {Record<string, unknown>} */
          defaults
        );
        __privateSet(this, _singleRunThresholdsMs, parseThresholds(defaultSettings.singleRunThresholdsMs, DEFAULT_SINGLE_RUN_THRESHOLDS_MS));
        __privateSet(this, _totalPerPageThresholdsMs, parseThresholds(
          defaultSettings.totalPerPageThresholdsMs,
          DEFAULT_TOTAL_PER_PAGE_THRESHOLDS_MS
        ));
      }
      __privateSet(this, _combinedThresholdsMs, parseThresholds(this.getFeatureSetting("combinedThresholdsMs"), DEFAULT_COMBINED_THRESHOLDS_MS));
      const singleRunSevereThresholdMs = this.getFeatureSetting("singleRunSevereThresholdMs");
      if (typeof singleRunSevereThresholdMs === "number" && Number.isFinite(singleRunSevereThresholdMs) && singleRunSevereThresholdMs > 0) {
        __privateSet(this, _singleRunSevereThresholdMs, singleRunSevereThresholdMs);
      }
      const totalPerPageSevereThresholdMs = this.getFeatureSetting("totalPerPageSevereThresholdMs");
      if (typeof totalPerPageSevereThresholdMs === "number" && Number.isFinite(totalPerPageSevereThresholdMs) && totalPerPageSevereThresholdMs > 0) {
        __privateSet(this, _totalPerPageSevereThresholdMs, totalPerPageSevereThresholdMs);
      }
      const combinedSevereThresholdMs = this.getFeatureSetting("combinedSevereThresholdMs");
      if (typeof combinedSevereThresholdMs === "number" && Number.isFinite(combinedSevereThresholdMs) && combinedSevereThresholdMs > 0) {
        __privateSet(this, _combinedSevereThresholdMs, combinedSevereThresholdMs);
      }
      const overrides = this.getFeatureSetting("detectorOverrides");
      if (overrides && typeof overrides === "object" && !Array.isArray(overrides)) {
        __privateSet(
          this,
          _detectorOverrides,
          /** @type {Record<string, Partial<DetectorThresholds>>} */
          overrides
        );
      }
      const maxSevere = this.getFeatureSetting("maxSeverePerPage");
      if (typeof maxSevere === "number" && Number.isFinite(maxSevere) && maxSevere > 0) {
        __privateSet(this, _maxSeverePerPage, Math.floor(maxSevere));
      }
    }
    _readBreakageReportSettings() {
      const maxDetectors = this.getFeatureSetting("breakageReportMaxDetectors");
      if (typeof maxDetectors === "number" && Number.isFinite(maxDetectors) && maxDetectors >= 0) {
        __privateSet(this, _breakageReportMaxDetectors, Math.floor(maxDetectors));
      }
      const minTotalMs = this.getFeatureSetting("breakageReportMinTotalMs");
      if (typeof minTotalMs === "number" && Number.isFinite(minTotalMs) && minTotalMs >= 0) {
        __privateSet(this, _breakageReportMinTotalMs, minTotalMs);
      }
    }
    /**
     * Threshold edges for a detector group, applying per-group overrides.
     *
     * @param {string} name
     * @returns {DetectorThresholds}
     */
    _thresholdsFor(name) {
      const override = hasOwnProperty.call(__privateGet(this, _detectorOverrides), name) ? __privateGet(this, _detectorOverrides)[name] : void 0;
      return {
        singleRunThresholdsMs: parseThresholds(override?.singleRunThresholdsMs, __privateGet(this, _singleRunThresholdsMs)),
        totalPerPageThresholdsMs: parseThresholds(override?.totalPerPageThresholdsMs, __privateGet(this, _totalPerPageThresholdsMs))
      };
    }
    /**
     * Add one detector run's duration to the frame accumulators.
     *
     * Called (fire-and-forget) by the `timeDetector` wrapper around detector
     * invocations. Invalid input is ignored — recording must never throw
     * back into a detector call site.
     *
     * @param {string} name - detector group
     * @param {number} durationMs
     * @param {string} [detail] - exact detector identity for single-run severe
     *   attribution, e.g. `adwalls.generic_en` within the `adwalls` group.
     *   Never appears in periodic event-type names.
     * @param {boolean} [failed] - whether the detector invocation threw or gave a failed result
     */
    record(name, durationMs, detail, failed = false) {
      if (!__privateGet(this, _active)) return;
      if (typeof name !== "string" || !NAME_PATTERN.test(name)) return;
      if (typeof durationMs !== "number" || !Number.isFinite(durationMs) || durationMs < 0) return;
      const stats = __privateGet(this, _detectors).get(name) ?? { runs: 0, totalMs: 0, worstMs: 0 };
      stats.runs += 1;
      stats.totalMs += durationMs;
      stats.worstMs = Math.max(stats.worstMs, durationMs);
      __privateGet(this, _detectors).set(name, stats);
      __privateSet(this, _combinedTotalMs, __privateGet(this, _combinedTotalMs) + durationMs);
      const attributed = typeof detail === "string" && NAME_PATTERN.test(detail) ? detail : name;
      const detailed = __privateGet(this, _detectorsDetailed).get(attributed) ?? { runs: 0, totalMs: 0, worstMs: 0 };
      detailed.runs += 1;
      detailed.totalMs += durationMs;
      detailed.worstMs = Math.max(detailed.worstMs, durationMs);
      __privateGet(this, _detectorsDetailed).set(attributed, detailed);
      const thresholds = this._thresholdsFor(name);
      this._emitCrossings(name, durationMs, stats, thresholds);
      if (failed === true) {
        this._emit(`${EVENT_PREFIX}_${name}_failed`);
      }
      this._checkSevere(name, durationMs, stats, attributed, thresholds);
      this._debugBroadcast({ name, attributed, durationMs: roundMs(durationMs), failed: failed === true });
    }
    /**
     * Emit `ran` and every newly crossed threshold edge for this run. All
     * counters are monotonic, so checking at each run is equivalent to
     * checking accumulated worst/total values — the at-most-once guard makes
     * each event fire exactly at its first crossing.
     *
     * @param {string} name
     * @param {number} durationMs
     * @param {DetectorStats} stats
     * @param {DetectorThresholds} thresholds
     */
    _emitCrossings(name, durationMs, stats, thresholds) {
      this._emit(`${EVENT_PREFIX}_${name}_ran`);
      for (const edge of thresholds.singleRunThresholdsMs) {
        if (durationMs > edge) this._emit(`${EVENT_PREFIX}_${name}_over${edge}ms`);
      }
      for (const edge of thresholds.totalPerPageThresholdsMs) {
        if (stats.totalMs > edge) this._emit(`${EVENT_PREFIX}_${name}_total_over${edge}ms`);
      }
      for (const edge of __privateGet(this, _combinedThresholdsMs)) {
        if (__privateGet(this, _combinedTotalMs) > edge) this._emit(`${EVENT_PREFIX}_combined_over${edge}ms`);
      }
    }
    /**
     * Snapshot of the exact per-detector accumulators for this frame, for
     * attachment to user-initiated breakage reports. Unlike the bucketed
     * events, values are exact and keyed by exact attribution (config IDs
     * such as `adwalls.generic_en` rather than the `adwalls` group).
     * Durations are rounded to 0.1ms to keep the payload compact —
     * finer precision is below timer granularity anyway.
     *
     * @returns {{ combinedTotalMs: number, detectors: Record<string, DetectorStats> } | undefined}
     */
    getStats() {
      if (!__privateGet(this, _active)) return void 0;
      const detectors = {};
      for (const [name, stats] of __privateGet(this, _detectorsDetailed)) {
        detectors[name] = {
          runs: stats.runs,
          totalMs: roundMs(stats.totalMs),
          worstMs: roundMs(stats.worstMs)
        };
      }
      return { combinedTotalMs: roundMs(__privateGet(this, _combinedTotalMs)), detectors };
    }
    /**
     * Bounded snapshot for breakage reports. Lists the detectors whose total
     * time in the frame reached `breakageReportMinTotalMs`, slowest first, up
     * to `breakageReportMaxDetectors`. `detectorsRan` counts every detector
     * that ran in the frame, listed or not. Returns undefined when the cap is
     * 0, so the report carries no detector timing.
     *
     * @returns {BreakageReportStats | undefined}
     */
    getBreakageReportStats() {
      if (!__privateGet(this, _active) || __privateGet(this, _breakageReportMaxDetectors) === 0) return void 0;
      const listed = [];
      for (const [name, stats] of __privateGet(this, _detectorsDetailed)) {
        if (stats.totalMs >= __privateGet(this, _breakageReportMinTotalMs)) listed.push([name, stats]);
      }
      listed.sort(([nameA, a2], [nameB, b2]) => b2.totalMs - a2.totalMs || (nameA < nameB ? -1 : 1));
      const detectors = {};
      for (const [name, stats] of listed.slice(0, __privateGet(this, _breakageReportMaxDetectors))) {
        detectors[name] = { runs: stats.runs, totalMs: roundMs(stats.totalMs), worstMs: roundMs(stats.worstMs) };
      }
      return { combinedTotalMs: roundMs(__privateGet(this, _combinedTotalMs)), detectorsRan: __privateGet(this, _detectorsDetailed).size, detectors };
    }
    /**
     * Fire immediate severe events for crossed edges at or above the
     * configured cutoff. Edges are emitted highest-first so the per-frame cap
     * preserves the strongest signals. Totals are checked against the
     * accumulated group and therefore attribute to that group, e.g. `adwalls`.
     * Without an explicit cutoff, the previous highest-edge behavior applies.
     *
     * @param {string} name
     * @param {number} durationMs
     * @param {DetectorStats} stats
     * @param {string} attributed - exact detector identity for severe attribution
     * @param {DetectorThresholds} thresholds
     */
    _checkSevere(name, durationMs, stats, attributed, thresholds) {
      const singleEdges = thresholds.singleRunThresholdsMs;
      const singleCutoff = __privateGet(this, _singleRunSevereThresholdMs) ?? singleEdges[singleEdges.length - 1];
      for (let i = singleEdges.length - 1; i >= 0; i--) {
        const edge = singleEdges[i];
        if (edge !== void 0 && singleCutoff !== void 0 && edge >= singleCutoff && durationMs > edge) {
          this._emitSevere("single", attributed, edge);
        }
      }
      const totalEdges = thresholds.totalPerPageThresholdsMs;
      const totalCutoff = __privateGet(this, _totalPerPageSevereThresholdMs) ?? totalEdges[totalEdges.length - 1];
      for (let i = totalEdges.length - 1; i >= 0; i--) {
        const edge = totalEdges[i];
        if (edge !== void 0 && totalCutoff !== void 0 && edge >= totalCutoff && stats.totalMs > edge) {
          this._emitSevere("total", name, edge);
        }
      }
      const combinedCutoff = __privateGet(this, _combinedSevereThresholdMs) ?? __privateGet(this, _combinedThresholdsMs)[__privateGet(this, _combinedThresholdsMs).length - 1];
      for (let i = __privateGet(this, _combinedThresholdsMs).length - 1; i >= 0; i--) {
        const edge = __privateGet(this, _combinedThresholdsMs)[i];
        if (edge !== void 0 && combinedCutoff !== void 0 && edge >= combinedCutoff && __privateGet(this, _combinedTotalMs) > edge) {
          this._emitSevere("combined", "combined", edge);
        }
      }
    }
    /**
     * Fire `detectorPerf_severe` immediately, at most once per frame per
     * detector, family and threshold, and at most `maxSeverePerPage` per frame
     * in total (blast-radius cap for a misconfigured threshold push).
     *
     * @param {SevereKind} kind
     * @param {string} detector
     * @param {number} thresholdMs
     */
    _emitSevere(kind, detector, thresholdMs) {
      if (__privateGet(this, _severeCount) >= __privateGet(this, _maxSeverePerPage)) return;
      const guardKey = `${SEVERE_EVENT_TYPE}:${kind}:${detector}:${thresholdMs}`;
      if (__privateGet(this, _emitted).has(guardKey)) return;
      __privateGet(this, _emitted).add(guardKey);
      __privateSet(this, _severeCount, __privateGet(this, _severeCount) + 1);
      if (this.isDebug) {
        __privateGet(this, _severeDebugLog).push({ kind, detector, thresholdMs });
      }
      void this._dispatch(SEVERE_EVENT_TYPE, { kind, detector, thresholdMs });
    }
    /**
     * Debug-only broadcast of the current stats snapshot to the page, for
     * test-page overlays during human testing. No-op unless the platform
     * set the debug flag, so production behaviour is unchanged. Failures
     * are swallowed: a page with a broken/removed EventTarget must not
     * break recording.
     *
     * INVARIANT: native release builds must never set the debug flag
     * (`args.debug`) on user pages — this event is page-observable and
     * exposes detector timing and severe-crossing attribution to any page
     * script with a listener. The debug flag is the sole gate.
     *
     * @param {{ name: string, attributed: string, durationMs: number, failed: boolean } | null} lastRun
     *   the run that triggered this broadcast, or null for the init broadcast
     */
    _debugBroadcast(lastRun) {
      if (!this.isDebug) return;
      try {
        const stats = this.getStats();
        if (!stats) return;
        const payload = {
          ...stats,
          severe: __privateGet(this, _severeDebugLog),
          lastRun
        };
        dispatchEvent?.(new CustomEvent2(DEBUG_STATS_EVENT_TYPE, { detail: JSON.stringify(payload) }));
      } catch {
      }
    }
    /**
     * Fire an event through webEvents, at most once per frame per event type.
     *
     * The at-most-once guard runs synchronously (before any await), so
     * repeated crossings cannot double-emit. Dispatch is fire-and-forget: the
     * call site does not await, and failures (e.g. webEvents not bundled on
     * this platform) are silently swallowed.
     *
     * @param {string} type
     */
    _emit(type) {
      if (__privateGet(this, _emitted).has(type)) return;
      __privateGet(this, _emitted).add(type);
      void this._dispatch(type);
    }
    /**
     * @param {string} type
     * @param {Record<string, unknown>} [data]
     */
    async _dispatch(type, data) {
      try {
        if (data === void 0) {
          await this.callFeatureMethod("webEvents", "fireEvent", { type });
        } else {
          await this.callFeatureMethod("webEvents", "fireEvent", { type, data });
        }
      } catch {
      }
    }
  };
  _active = new WeakMap();
  _detectors = new WeakMap();
  _detectorsDetailed = new WeakMap();
  _combinedTotalMs = new WeakMap();
  _emitted = new WeakMap();
  _singleRunThresholdsMs = new WeakMap();
  _totalPerPageThresholdsMs = new WeakMap();
  _combinedThresholdsMs = new WeakMap();
  _singleRunSevereThresholdMs = new WeakMap();
  _totalPerPageSevereThresholdMs = new WeakMap();
  _combinedSevereThresholdMs = new WeakMap();
  _detectorOverrides = new WeakMap();
  _severeCount = new WeakMap();
  _maxSeverePerPage = new WeakMap();
  _breakageReportMaxDetectors = new WeakMap();
  _breakageReportMinTotalMs = new WeakMap();
  _severeDebugLog = new WeakMap();
  function timeDetector(feature, name, fn, detail, isFailed) {
    const t0 = performanceNow();
    let failed = true;
    try {
      const result = fn();
      failed = isFailed?.(result) ?? false;
      return result;
    } finally {
      const durationMs = performanceNow() - t0;
      void reportDuration(feature, name, durationMs, detail, failed);
    }
  }
  async function reportDuration(feature, name, durationMs, detail, failed) {
    try {
      await feature.callFeatureMethod("detectorPerf", "record", name, durationMs, detail, failed);
    } catch {
    }
  }

  // src/features/web-detection/model/core.js
  var _brand;
  var _Failure = class _Failure {
    /**
     * @param {string} [error] - for a throw, the name of the thrown value's constructor, and for a value
     * that does not fit the config, what did not fit, for debugging
     * @param {string} [path] - the config path of the expression it arose at
     */
    constructor(error, path) {
      __privateAdd(this, _brand, true);
      this.error = error;
      this.path = path;
    }
    /**
     * The failure at the expression it arose at: itself once it has a path, which it keeps as it propagates.
     *
     * @param {string} path
     * @returns {Failure}
     */
    at(path) {
      return this.path === void 0 ? new _Failure(this.error, path) : this;
    }
    /**
     * @param {object} value
     * @returns {boolean}
     */
    static has(value) {
      return __privateIn(_brand, value);
    }
  };
  _brand = new WeakMap();
  var Failure = _Failure;
  function isFailure(value) {
    return typeof value === "object" && value !== null && Failure.has(value);
  }
  function mismatch(message) {
    return new Failure(message);
  }
  function thrownFailure(thrown) {
    return new Failure(errorName(thrown));
  }
  function thrownMessage(thrown) {
    if (thrown === null || typeof thrown !== "object" && typeof thrown !== "function") return String(thrown);
    try {
      const message = getOwnPropertyDescriptor(thrown, "message")?.value;
      if (typeof message === "string") return message;
    } catch {
    }
    return errorName(thrown) ?? "unknown";
  }
  function errorName(thrown) {
    try {
      for (let current = getPrototypeOf(thrown); current !== null; current = getPrototypeOf(current)) {
        const constructor = getOwnPropertyDescriptor(current, "constructor")?.value;
        const name = typeof constructor === "function" ? getOwnPropertyDescriptor(constructor, "name")?.value : void 0;
        if (typeof name === "string") return name;
      }
    } catch {
    }
    return void 0;
  }
  var DetectionError = class extends Error {
    constructor() {
      super(...arguments);
      /** @type {string | undefined} the config path of the expression it arose at, set as it leaves that expression */
      __publicField(this, "path");
    }
  };
  function errorPath(error, path) {
    if (error instanceof DetectionError) {
      error.path ??= path;
      return error.path;
    }
    return path;
  }
  var ConfigParseError = class extends Error {
    /**
     * @param {string} path - JSON path to the offending config
     * @param {string} message
     */
    constructor(path, message) {
      super(`${path}: ${message}`);
    }
  };
  var NAME_PATTERN2 = /^[a-zA-Z][a-zA-Z0-9_]*$/;
  var ACTION_KEYS = /* @__PURE__ */ new Set(["fireEvent", "breakageReportData", "define"]);
  var EXPRESSION_KEYS = /* @__PURE__ */ new Set([
    "element",
    "text",
    "api",
    "self",
    "expr",
    "only",
    "sum",
    "mul",
    "div",
    "if",
    "any",
    "all",
    "none",
    "ref"
  ]);
  function isExpressionObject(raw) {
    return isPlainObject(raw) && objectKeys(raw).some((key) => EXPRESSION_KEYS.has(key));
  }
  function isPlainObject(value) {
    return typeof value === "object" && value !== null && !isArray(value);
  }
  function rejectUnknownKeys(raw, allowed, path) {
    for (const key of objectKeys(raw)) {
      if (!allowed.includes(key)) throw new ConfigParseError(path, `unknown key '${key}'`);
    }
  }
  function asArray(value) {
    return isArray(value) ? value : [value];
  }
  function isScalar(value) {
    return value === null || typeof value === "string" || typeof value === "number" || typeof value === "boolean";
  }
  function decides(kind) {
    return [kind === "any" || kind === "none", kind === "any"];
  }
  function typeName(value) {
    if (value === null) return "null";
    if (isArray(value)) return "array";
    return typeof value;
  }
  function getOrCreate(map, key, create) {
    let value = map.get(key);
    if (value === void 0) {
      value = create(key);
      map.set(key, value);
    }
    return value;
  }
  var newMap = () => /* @__PURE__ */ new Map();

  // src/features/web-detection/model/lists.js
  var _iterator, _failedWhole;
  var ItemBuffer = class {
    /**
     * @param {Iterator<unknown> | Failure} iterator
     * @param {ListShortcuts} [shortcuts]
     */
    constructor(iterator, shortcuts = {}) {
      /** @type {unknown[]} */
      __publicField(this, "values", []);
      /** Whether it is the condition leaf, `element` without `field` or `text`, which under any / all / none is one boolean, whether it has an item */
      __publicField(this, "leaf", false);
      /** @type {Failure | undefined} */
      __publicField(this, "failure");
      __publicField(this, "done", false);
      /** @type {Iterator<unknown> | undefined} */
      __privateAdd(this, _iterator);
      /** Whether the source failed as a whole, which every placement reaches, a length cut at 0 included */
      __privateAdd(this, _failedWhole, false);
      this.shortcuts = shortcuts;
      if (isFailure(iterator)) {
        this.failure = iterator;
        this.done = true;
        __privateSet(this, _failedWhole, true);
      } else {
        __privateSet(this, _iterator, iterator);
      }
    }
    /**
     * @param {object} value
     * @returns {boolean}
     */
    static has(value) {
      return __privateIn(_iterator, value);
    }
    /** Whether any item has been pulled, or the source failed as a whole. */
    get started() {
      return this.values.length > 0 || this.done;
    }
    /**
     * Pull items until `count` values are held, the source ends, or an item fails.
     *
     * @param {number} count
     * @returns {Failure | undefined} the failure reached before `count` values, if any
     */
    pull(count) {
      while (this.values.length < count && !this.done) {
        const next = (
          /** @type {Iterator<unknown>} */
          __privateGet(this, _iterator).next()
        );
        if (next.done) {
          this.done = true;
        } else if (isFailure(next.value)) {
          this.failure = next.value;
          this.done = true;
        } else {
          this.values.push(next.value);
        }
      }
      return this.values.length < count || __privateGet(this, _failedWhole) ? this.failure : void 0;
    }
  };
  _iterator = new WeakMap();
  _failedWhole = new WeakMap();
  function isItemBuffer(value) {
    return typeof value === "object" && value !== null && ItemBuffer.has(value);
  }
  function listMembers(value, ctx) {
    if (isArray(value)) return arrayMembers(value);
    const iteratorMethod = ctx.reader.iteratorMethod(value);
    if (iteratorMethod === void 0 || isFailure(iteratorMethod)) return iteratorMethod;
    const node = ctx.reader.isNode(value);
    if (isFailure(node)) return node;
    return node ? void 0 : iteratedMembers(value, iteratorMethod);
  }
  function asList(value, ctx) {
    if (isItemBuffer(value)) return value;
    const members = listMembers(value, ctx);
    return members === void 0 ? void 0 : new ItemBuffer(members);
  }
  function* arrayMembers(array) {
    for (let i = 0; ; i++) {
      let item;
      try {
        if (i >= array.length) return;
        item = array[i];
      } catch (e) {
        yield thrownFailure(e);
        return;
      }
      yield item;
    }
  }
  function* iteratedMembers(value, iteratorMethod) {
    let iterator;
    for (; ; ) {
      let item;
      try {
        iterator ??= /** @type {Iterator<unknown>} */
        ReflectApply(iteratorMethod, value, []);
        const next = iterator.next();
        if (next.done) return;
        item = next.value;
      } catch (e) {
        yield thrownFailure(e);
        return;
      }
      yield item;
    }
  }

  // src/features/web-detection/predicates/fields.js
  function readPath(reader, root, names, args) {
    let current = root;
    for (let i = 0; i < names.length; i++) {
      if (current === null || current === void 0) return void 0;
      const name = (
        /** @type {string} */
        names[i]
      );
      if (args && i === names.length - 1) {
        current = reader.call(current, name, args);
      } else if (name === "length" && typeof current === "string") {
        current = current.length;
      } else {
        current = reader.read(current, name);
      }
      if (isFailure(current)) return current;
    }
    return current;
  }
  function compileArgs(raw, path, hooks) {
    if (!isArray(raw)) throw new ConfigParseError(path, "`args` must be an array");
    return raw.map((entry, i) => hooks.expression(entry, `${path}.${i}`, "value"));
  }
  function evaluateArgs(expressions, ctx) {
    const values = [];
    for (const expression of expressions) {
      const value = ctx.arg(expression);
      if (isFailure(value)) return value;
      values.push(value);
    }
    return values;
  }
  function compilePath(raw, path, hooks) {
    if (typeof raw !== "string" || raw === "") throw new ConfigParseError(path, "a path must be a non-empty string");
    const names = raw.split(".");
    if (names.some((name) => name === "")) throw new ConfigParseError(path, `empty name in path '${raw}'`);
    names.forEach((name) => hooks.names.add(name));
    return names;
  }
  function parsePathBody(rawBody, path, hooks, key, allowed) {
    const raw = typeof rawBody === "string" ? { path: rawBody } : rawBody;
    if (!isPlainObject(raw)) throw new ConfigParseError(path, `\`${key}\` takes a path or an object`);
    rejectUnknownKeys(raw, allowed, path);
    if (raw.path !== void 0) return { raw, names: compilePath(raw.path, `${path}.path`, hooks) };
    if (raw.args !== void 0) throw new ConfigParseError(path, "`args` needs `path`");
    if (key !== "self") throw new ConfigParseError(path, `\`${key}\` needs \`path\``);
    return { raw, names: [] };
  }
  function compileField(raw, path, hooks) {
    if (isExpressionObject(raw)) {
      return hooks.item((binder) => ({ path, names: [], binder, expression: hooks.expression(raw, path, "value") }));
    }
    const body = parsePathBody(raw, path, hooks, "field", ["path", "args"]);
    const field = { path, names: body.names };
    const rawArgs = body.raw.args;
    if (rawArgs !== void 0) {
      hooks.item((binder) => {
        field.binder = binder;
        field.args = compileArgs(rawArgs, `${path}.args`, hooks);
      });
    }
    return field;
  }
  function readField(ctx, root, field) {
    const binder = field.binder;
    const value = binder ? ctx.bind(binder, root, () => readFieldOf(ctx, root, field)) : readFieldOf(ctx, root, field);
    return isFailure(value) ? value.at(field.path) : value;
  }
  function readFieldOf(ctx, root, field) {
    if (field.expression !== void 0) return ctx.arg(field.expression);
    const args = field.args && evaluateArgs(field.args, ctx);
    if (isFailure(args)) return args;
    return readPath(ctx.reader, root, field.names, args);
  }

  // src/features/web-detection/predicates/predicates.js
  function compileWhere(raw, path, hooks) {
    return hooks.item((binder) => {
      const predicate = compilePredicate(raw, "item", path, hooks);
      return { kind: "where", binder, predicate, path, scalar: predicate.scalar };
    });
  }
  var OPERATORS = /* @__PURE__ */ new Set(["eq", "in", "lt", "lte", "gt", "gte", "fails", "type"]);
  var COMBINATORS = /* @__PURE__ */ new Set(["any", "all", "none"]);
  var FIRST_OPERATORS = ["fails", "type"];
  var TYPE_NAMES = /* @__PURE__ */ new Set(["number", "string", "boolean", "null", "undefined", "array", "object", "function", "symbol", "bigint"]);
  var isTypeName = (name) => TYPE_NAMES.has(name);
  function testPredicate(predicate, subject, ctx) {
    return lowered(predicate)(subject, ctx);
  }
  var LOWERED = /* @__PURE__ */ new WeakMap();
  function lowered(predicate) {
    return getOrCreate(LOWERED, predicate, lower);
  }
  function lower(predicate) {
    switch (predicate.kind) {
      case "compare": {
        const compare = COMPARE[predicate.op];
        if (!("operand" in predicate)) {
          const literal = (
            /** @type {number} */
            predicate.value
          );
          return (subject) => isFailure(subject) ? subject : compare(
            /** @type {number} */
            subject,
            literal
          );
        }
        const operand = predicate.operand;
        return (subject, ctx) => {
          if (isFailure(subject)) return subject;
          const value = ctx.operand(operand);
          return isFailure(value) ? value : compare(
            /** @type {number} */
            subject,
            /** @type {number} */
            value
          );
        };
      }
      case "combine": {
        const [decider, decided] = decides(predicate.combinator);
        const entries = predicate.entries.map(lowered);
        return (subject, ctx) => {
          let result = !decided;
          for (const entry of entries) {
            const held = entry(subject, ctx);
            if (isFailure(held)) return held;
            if (held === decider) result = decided;
          }
          return result;
        };
      }
      case "read": {
        const field = predicate.field;
        const next = lowered(predicate.next);
        return (subject, ctx) => isFailure(subject) ? subject : next(readField(ctx, subject, field), ctx);
      }
      case "where": {
        const binder = predicate.binder;
        const inner = lowered(predicate.predicate);
        return (subject, ctx) => ctx.bind(binder, subject, () => inner(subject, ctx));
      }
      case "in": {
        const entries = predicate.entries;
        return (subject, ctx) => isFailure(subject) ? subject : testIn(entries, subject, ctx);
      }
      case "guarded": {
        const guard = lowered(predicate.guard);
        const rest = lowered(predicate.rest);
        return (subject, ctx) => {
          const held = guard(subject, ctx);
          if (held !== true) return held;
          return rest(subject, ctx);
        };
      }
      case "fails": {
        const expected = predicate.expected;
        return (subject) => isFailure(subject) ? expected : !expected;
      }
      case "type": {
        const names = predicate.names;
        return (subject) => isFailure(subject) ? subject : names.includes(typeName(subject));
      }
      case "always":
        return (subject) => isFailure(subject) ? subject : true;
      case "expression": {
        const expression = predicate.expression;
        return (subject, ctx) => isFailure(subject) ? subject : ctx.test(expression);
      }
      default:
        throw new DetectionError(`unknown predicate '${/** @type {{ kind: string }} */
        predicate.kind}'`);
    }
  }
  function testIn(entries, subject, ctx) {
    let found = false;
    for (const entry of entries) {
      if ("literal" in entry) {
        if (subject === entry.literal) found = true;
        continue;
      }
      const value = ctx.read(entry.operand);
      if (isFailure(value)) return value;
      const items = ctx.items(value);
      if (isFailure(items)) return items;
      if (!items) {
        if (subject === value) found = true;
        continue;
      }
      for (let j2 = 0; j2 < items.length; j2++) if (items[j2] === subject) found = true;
    }
    return found;
  }
  function isItemExpression(raw) {
    return isPlainObject(raw) && objectKeys(raw).some((key) => EXPRESSION_KEYS.has(key) && !COMBINATORS.has(key));
  }
  function compilePredicate(raw, level, path, hooks) {
    if (isScalar(raw)) return compileComparison("eq", raw, path, hooks);
    if (isArray(raw)) {
      throw new ConfigParseError(
        path,
        'an array is not a predicate: `{"in": [...]}` tests for one of several values, and `{"any": [...]}` one of several predicates'
      );
    }
    if (!isPlainObject(raw)) throw new ConfigParseError(path, "a predicate must be a literal or an object");
    if (level === "item" && isItemExpression(raw)) {
      return { kind: "expression", expression: hooks.expression(raw, path, "boolean"), path, scalar: false };
    }
    return compileObject(raw, level, path, hooks);
  }
  function combine(combinator, entries, path) {
    return { kind: "combine", combinator, entries, path, scalar: entries.some((entry) => entry.scalar) };
  }
  function compileObject(raw, level, path, hooks) {
    const keys = objectKeys(raw);
    const hasField2 = keys.includes("field");
    const hasIs = keys.includes("is");
    if (hasField2 !== hasIs) {
      throw new ConfigParseError(path, "`field` and `is` go together in a predicate");
    }
    const isFirst = (key) => level === "value" && FIRST_OPERATORS.includes(key);
    const first = [];
    const rest = [];
    for (const key of [...FIRST_OPERATORS.filter((key2) => isFirst(key2) && keys.includes(key2)), ...keys.filter((key2) => !isFirst(key2))]) {
      const keyPath = `${path}.${key}`;
      const value = raw[key];
      if (key === "is") continue;
      const entries = isFirst(key) ? first : rest;
      if (key === "any" || key === "all" || key === "none") {
        entries.push(
          combine(
            key,
            asArray(value).map((entry, i) => compilePredicate(entry, level, isArray(value) ? `${keyPath}.${i}` : keyPath, hooks)),
            keyPath
          )
        );
      } else if (key === "field") {
        const field = compileField(value, keyPath, hooks);
        entries.push(readThen(field, compilePredicate(raw.is, "value", `${path}.is`, hooks), keyPath));
      } else if (level === "value" && OPERATORS.has(key)) {
        entries.push(compileOperator(key, value, keyPath, hooks));
      } else {
        const names = compilePath(key, keyPath, hooks);
        entries.push(readThen({ path: keyPath, names }, compilePredicate(value, "value", keyPath, hooks), keyPath));
      }
    }
    if (first.length === 0 && rest.length === 0) return { kind: "always", path, scalar: false };
    if (first.length === 0) return combine("all", rest, path);
    const guard = combine("all", first, path);
    const others = combine("all", rest, path);
    return { kind: "guarded", guard, rest: others, path, scalar: guard.scalar || others.scalar };
  }
  function readThen(field, next, path) {
    return { kind: "read", field, next, path, scalar: false };
  }
  function compileOperator(operator, raw, path, hooks) {
    switch (operator) {
      case "fails":
        return { kind: "fails", expected: expectBoolean(raw, path), path, scalar: false };
      case "type": {
        const names = asArray(raw);
        if (!names.every(isTypeName)) {
          throw new ConfigParseError(path, `unknown type name '${String(names.find((name) => !isTypeName(name)))}'`);
        }
        return { kind: "type", names, path, scalar: false };
      }
      case "in":
        return compileIn(raw, path, hooks);
      default:
        return compileComparison(
          /** @type {Comparison} */
          operator,
          raw,
          path,
          hooks
        );
    }
  }
  function expectBoolean(raw, path) {
    if (typeof raw !== "boolean") throw new ConfigParseError(path, "expected a boolean");
    return raw;
  }
  function compileIn(raw, path, hooks) {
    const entries = asArray(raw).map(
      (entry, i) => isScalar(entry) ? { literal: entry } : { operand: hooks.expression(entry, isArray(raw) ? `${path}.${i}` : path, "value") }
    );
    return { kind: "in", entries, path, scalar: true };
  }
  var COMPARE = {
    eq: (a2, b2) => a2 === b2,
    lt: (a2, b2) => a2 < b2,
    lte: (a2, b2) => a2 <= b2,
    gt: (a2, b2) => a2 > b2,
    gte: (a2, b2) => a2 >= b2
  };
  function compileComparison(operator, raw, path, hooks) {
    if (operator === "eq" ? isScalar(raw) : typeof raw === "number") {
      return { kind: "compare", op: operator, value: raw, path, scalar: true };
    }
    return { kind: "compare", op: operator, operand: hooks.expression(raw, path, "value"), path, scalar: true };
  }

  // src/features/web-detection/sources/common.js
  function* selectItems(items, { where, field }, ctx) {
    for (const item of items) {
      if (where) {
        const held = testPredicate(where, item, ctx);
        if (isFailure(held)) {
          yield held;
          return;
        }
        if (!held) continue;
      }
      const value = field ? readField(ctx, item, field) : item;
      yield value;
      if (isFailure(value)) return;
    }
  }
  function parseItemKeys(raw, path, hooks) {
    const keys = {};
    if (raw.where !== void 0) keys.where = compileWhere(raw.where, `${path}.where`, hooks);
    if (raw.field !== void 0) keys.field = compileField(raw.field, `${path}.field`, hooks);
    return keys;
  }
  function stringList(raw, path) {
    const list = isArray(raw) ? raw : [raw];
    if (list.some((entry) => typeof entry !== "string")) throw new ConfigParseError(path, "expected a string or an array of strings");
    return (
      /** @type {string[]} */
      list
    );
  }

  // src/features/web-detection/sources/api.js
  function parseApiBody(rawBody, path, hooks, key = "api") {
    const { raw, names } = parsePathBody(rawBody, path, hooks, key, ["path", "args", "where", "field"]);
    const body = { names, ...parseItemKeys(raw, path, hooks) };
    if (raw.args !== void 0) body.args = compileArgs(raw.args, `${path}.args`, hooks);
    const receiver = raw.args === void 0 ? names : names.slice(0, -1);
    if (key === "api" && receiver.length > 0) hooks.paths.add(receiver.join("."));
    return body;
  }
  function apiSource(global) {
    return {
      key: "api",
      parse: (raw, path, hooks, key) => parseApiBody(raw, path, hooks, key),
      read(bodies, ctx) {
        const body = (
          /** @type {ApiBody} */
          bodies[0]
        );
        let base = body.root === void 0 ? global : ctx.read(body.root);
        if (isFailure(base)) return base;
        if (isItemBuffer(base)) {
          const failure = base.pull(Infinity);
          if (failure) return failure;
          base = base.values;
        }
        const args = body.args && evaluateArgs(body.args, ctx);
        if (isFailure(args)) return args;
        const result = readPath(ctx.reader, base, body.names, args);
        if (isFailure(result)) return result;
        if (body.where || body.field) {
          const members = listMembers(result, ctx);
          if (isFailure(members)) return members;
          if (members) return new ItemBuffer(selectItems(members, body, ctx));
          if (body.where) return mismatch("`where` on a value that is not a list");
        }
        return body.field ? readField(ctx, result, body.field) : result;
      }
    };
  }

  // src/features/web-detection/sources/roots.js
  function parseRoot(raw, path, hooks) {
    if (raw === void 0) return void 0;
    return { entries: asArray(raw).map((entry, i) => hooks.expression(entry, isArray(raw) ? `${path}.${i}` : path, "root")) };
  }
  function resolveRoots(root, ctx) {
    if (!root) return [document];
    const nodes = [];
    for (const entry of root.entries) {
      const value = ctx.read(entry);
      if (isFailure(value)) return value;
      const failure = collectRootNodes(value, nodes, ctx);
      if (failure) return failure;
    }
    return outermost(nodes);
  }
  function collectRootNodes(value, nodes, ctx) {
    if (value === null || value === void 0) return void 0;
    let values;
    if (typeof value === "string") {
      try {
        values = document.querySelectorAll(value);
      } catch (e) {
        return thrownFailure(e);
      }
    } else if (isItemBuffer(value)) {
      const failure = value.pull(Infinity);
      if (failure) return failure;
      values = value.values;
    } else {
      const members = listMembers(value, ctx);
      if (isFailure(members)) return members;
      values = members ?? [value];
    }
    for (const node of values) {
      if (isFailure(node)) return node;
      const isNode = ctx.reader.isNode(node);
      if (isFailure(isNode)) return isNode;
      if (!isNode) return mismatch("a root is a selector, a node or a list of nodes");
      nodes.push(
        /** @type {Node} */
        node
      );
    }
    return void 0;
  }
  function outermost(nodes) {
    nodes.sort((a2, b2) => a2 === b2 ? 0 : a2.compareDocumentPosition(b2) & 4 ? -1 : 1);
    const roots = [];
    for (const node of nodes) {
      if (roots.some((kept) => kept.contains(node))) continue;
      roots.push(node);
    }
    return (
      /** @type {ParentNode[]} */
      roots
    );
  }

  // src/features/web-detection/sources/visibility.js
  function isVisible(element) {
    const style = getComputedStyle(element);
    const rect = element.getBoundingClientRect();
    return rect.width > 0.5 && rect.height > 0.5 && style.display !== "none" && style.visibility !== "hidden" && parseFloat(style.opacity) > 0.05;
  }
  var contentDomParser;
  var CONTENT_METADATA_SELECTORS = "base,link,meta,script,style,template,title,desc";
  var CONTENT_MEDIA_SELECTORS = "video,canvas,embed,object,audio,map,form,input,textarea,select,button,img,svg";
  var CONTENT_TEXT_PARSE_LIMIT = 5e4;
  function hasContent(element) {
    if ((element.textContent || "").length > CONTENT_TEXT_PARSE_LIMIT) {
      return true;
    }
    if (!contentDomParser) {
      contentDomParser = new DOMParser();
    }
    const parsed = contentDomParser.parseFromString(element.outerHTML, "text/html").documentElement;
    parsed.querySelectorAll(CONTENT_METADATA_SELECTORS).forEach((el) => el.remove());
    if ((parsed.innerText || parsed.textContent || "").trim() !== "") {
      return true;
    }
    if (parsed.querySelector(CONTENT_MEDIA_SELECTORS) !== null) {
      return true;
    }
    return [...parsed.querySelectorAll("iframe")].some((frame) => {
      return !frame.hidden && frame.src !== "" && frame.src !== "about:blank";
    });
  }

  // src/features/web-detection/sources/element.js
  var VISIBILITIES = ["visible", "hidden", "any", "content"];
  function isPresenceOnly(body) {
    return body.visibility === "any" && !body.where && !body.field;
  }
  var elementSource = {
    key: "element",
    parse(raw, path, hooks) {
      if (!isPlainObject(raw)) throw new ConfigParseError(path, "`element` takes an object");
      rejectUnknownKeys(raw, ["selector", "visibility", "where", "field", "root"], path);
      const visibility = raw.visibility ?? "any";
      if (typeof visibility !== "string" || !VISIBILITIES.includes(visibility)) {
        throw new ConfigParseError(`${path}.visibility`, `unknown visibility '${String(visibility)}'`);
      }
      return {
        selector: stringList(raw.selector, `${path}.selector`).join(", "),
        visibility: (
          /** @type {ElementBody['visibility']} */
          visibility
        ),
        root: parseRoot(raw.root, `${path}.root`, hooks),
        ...parseItemKeys(raw, path, hooks)
      };
    },
    read(bodies, ctx) {
      return new ItemBuffer(selectElements(bodies, ctx), {
        hasAny() {
          if (!bodies.every(isPresenceOnly)) return void 0;
          for (const body of bodies) {
            const roots = resolveRoots(body.root, ctx);
            if (isFailure(roots)) return void 0;
            try {
              if (roots.some((root) => root.querySelector(body.selector) !== null)) return true;
            } catch {
              return void 0;
            }
          }
          return false;
        },
        count() {
          if (!bodies.every(isPresenceOnly)) return void 0;
          let count = 0;
          for (const body of bodies) {
            const roots = resolveRoots(body.root, ctx);
            if (isFailure(roots)) return void 0;
            for (const root of roots) {
              const elements = selectorMatches(body.selector, root);
              if (isFailure(elements)) return void 0;
              count += elements.length;
            }
          }
          return count;
        }
      });
    }
  };
  function passesVisibility(element, visibility) {
    switch (visibility) {
      case "any":
        return true;
      case "visible":
        return isVisible(element);
      case "hidden":
        return !isVisible(element);
      case "content":
        return hasContent(element);
    }
  }
  function* selectElements(bodies, ctx) {
    for (const body of bodies) {
      const roots = resolveRoots(body.root, ctx);
      if (isFailure(roots)) {
        yield roots;
        return;
      }
      for (const root of roots) {
        const elements = selectorMatches(body.selector, root);
        if (isFailure(elements)) {
          yield elements;
          return;
        }
        yield* selectItems(visibleElements(body, elements), body, ctx);
      }
    }
  }
  function selectorMatches(selector, root) {
    try {
      return root.querySelectorAll(selector);
    } catch (e) {
      return thrownFailure(e);
    }
  }
  function* visibleElements(body, elements) {
    for (const element of elements) {
      if (passesVisibility(element, body.visibility)) yield element;
    }
  }

  // src/features/web-detection/sources/text.js
  var ORDERED_NODE_SNAPSHOT_TYPE = 7;
  var compiledXPaths = /* @__PURE__ */ new WeakMap();
  function compileXPath(expression) {
    const byExpression = getOrCreate(compiledXPaths, document, newMap);
    return getOrCreate(byExpression, expression, createExpression);
  }
  var createExpression = (expression) => document.createExpression(expression, null);
  var DEFAULT_CHUNK_SIZE = 8192;
  var CHUNK_TAIL_RATIO = 16;
  var MAX_WORD_LENGTH = 64;
  function isWordCode(code) {
    return code >= 97 && code <= 122 || // a-z
    code >= 65 && code <= 90 || // A-Z
    code >= 48 && code <= 57 || // 0-9
    code === 95;
  }
  function resolveXPathConfig(config) {
    const chunkSize = config?.chunkSize ?? DEFAULT_CHUNK_SIZE;
    const chunkTail = config?.chunkTail ?? Math.floor(chunkSize / CHUNK_TAIL_RATIO);
    return { chunkSize, chunkTail };
  }
  function tailStart(buffer, chunkTail) {
    let cut = buffer.length - chunkTail;
    if (cut <= 0) return 0;
    const limit = Math.max(0, cut - Math.min(chunkTail, MAX_WORD_LENGTH));
    while (cut > limit && isWordCode(buffer.charCodeAt(cut - 1))) cut--;
    return cut;
  }
  function selectedText(expression, contextNode, ctx) {
    return ctx.task.of(contextNode, `xpath:${expression}`, () => {
      const snapshot = compileXPath(expression).evaluate(contextNode, ORDERED_NODE_SNAPSHOT_TYPE, null);
      const texts = [];
      return {
        length: snapshot.snapshotLength,
        at(i) {
          let text2 = texts[i];
          if (text2 === void 0) {
            text2 = snapshot.snapshotItem(i)?.textContent || "";
            texts[i] = text2;
          }
          return text2;
        }
      };
    });
  }
  function* xpathChunks(selected, { chunkSize, chunkTail }) {
    let buffer = "";
    let pending = 0;
    for (let i = 0; i < selected.length; i++) {
      const text2 = selected.at(i);
      buffer += text2;
      pending += text2.length;
      if (chunkSize > 0 && pending >= chunkSize) {
        const end = tailStart(buffer, chunkTail);
        const chunk = { text: buffer, end, next: end };
        yield chunk;
        buffer = buffer.slice(chunk.next);
        pending = 0;
      }
    }
    yield { text: buffer, end: Infinity, next: buffer.length };
  }
  function nextMatch({ pattern, chunk }) {
    const match = pattern.exec(chunk.text);
    if (!match || match.index >= chunk.end) return void 0;
    if (match[0] === "") pattern.lastIndex++;
    chunk.next = Math.max(chunk.end, pattern.lastIndex);
    return match[0];
  }
  var textSource = {
    key: "text",
    parse(raw, path, hooks) {
      if (!isPlainObject(raw)) throw new ConfigParseError(path, "`text` takes an object");
      rejectUnknownKeys(raw, ["pattern", "selector", "xpath", "xpathConfig", "root"], path);
      const patterns = stringList(raw.pattern, `${path}.pattern`);
      const xpaths = raw.xpath === void 0 ? [] : stringList(raw.xpath, `${path}.xpath`);
      const root = parseRoot(raw.root, `${path}.root`, hooks);
      let selectors;
      if (raw.selector !== void 0) {
        selectors = stringList(raw.selector, `${path}.selector`);
      } else {
        selectors = xpaths.length > 0 || root ? [] : ["body"];
      }
      return {
        // A disjunction of no patterns matches nothing, where joining them would give '', which matches everywhere
        pattern: new RegExp(patterns.length > 0 ? patterns.join("|") : "(?!)", "gi"),
        selectors,
        xpaths,
        chunking: resolveXPathConfig(
          /** @type {ConditionTypes['text']['xpathConfig']} */
          raw.xpathConfig
        ),
        root,
        rootIsSource: root !== void 0 && raw.selector === void 0 && xpaths.length === 0
      };
    },
    read(bodies, ctx) {
      return new ItemBuffer(textMatches(bodies, ctx), {
        count: () => countTextMatches(bodies, ctx)
      });
    }
  };
  function textElements(body, root) {
    if (body.selectors.length > 0) return root.querySelectorAll(body.selectors.join(", "));
    return body.rootIsSource ? [root] : [];
  }
  function* textSegments(bodies, ctx) {
    for (const body of bodies) {
      const pattern = new RegExp(body.pattern);
      const roots = resolveRoots(body.root, ctx);
      if (isFailure(roots)) {
        yield roots;
        return;
      }
      for (const root of roots) {
        let elements;
        try {
          elements = textElements(body, root);
        } catch (e) {
          yield thrownFailure(e);
          return;
        }
        for (const element of elements) {
          const text2 = ctx.task.of(element, "textContent", () => element.textContent || "");
          pattern.lastIndex = 0;
          yield { pattern, chunk: { text: text2, end: Infinity, next: text2.length } };
        }
        for (const expression of body.xpaths) {
          let selected;
          try {
            selected = selectedText(expression, root, ctx);
          } catch (e) {
            yield thrownFailure(e);
            return;
          }
          for (const chunk of xpathChunks(selected, body.chunking)) {
            pattern.lastIndex = 0;
            yield { pattern, chunk };
          }
        }
      }
    }
  }
  function* textMatches(bodies, ctx) {
    for (const segment of textSegments(bodies, ctx)) {
      if (isFailure(segment)) {
        yield segment;
        return;
      }
      for (let match = nextMatch(segment); match !== void 0; match = nextMatch(segment)) yield match;
    }
  }
  function countTextMatches(bodies, ctx) {
    let count = 0;
    for (const segment of textSegments(bodies, ctx)) {
      if (isFailure(segment)) return void 0;
      while (nextMatch(segment) !== void 0) count++;
    }
    return count;
  }

  // src/features/web-detection/sources/index.js
  function pageSources(global) {
    return { element: elementSource, text: textSource, api: apiSource(global) };
  }

  // src/features/web-detection/compile/positions.js
  function givesList(node) {
    switch (node.kind) {
      case "source":
      case "ref":
      case "item":
      case "only":
      case "list":
        return true;
      case "if":
        return occurrenceGivesList(node.then) || node.else !== void 0 && occurrenceGivesList(node.else);
      case "sequence": {
        const last2 = node.elements[node.elements.length - 1];
        return last2 !== void 0 && occurrenceGivesList(last2);
      }
      case "expr":
      case "using":
        return occurrenceGivesList(node.operand);
      default:
        return false;
    }
  }
  function occurrenceGivesList(node) {
    return !node.is && givesList(node);
  }
  function finish(scope) {
    for (const { node, single: single2 } of scope.slots) {
      const leaf = single2 === "boolean" && isPresenceLeaf(node);
      node.position = givesList(node) && !leaf ? "spread" : single2;
      node.single = single2;
    }
  }
  function isPresenceLeaf(node) {
    let current = node;
    while ((current.kind === "expr" || current.kind === "using") && !current.operand.is) current = current.operand;
    return current.kind === "source" && current.leaf;
  }

  // src/features/web-detection/compile/compile.js
  var MODIFIER_KEYS = /* @__PURE__ */ new Set(["using", "is"]);
  var BRANCH_KEYS = /* @__PURE__ */ new Set(["then", "else"]);
  var Scope = class {
    /**
     * @param {PageSources} sources
     */
    constructor(sources) {
      /** @type {Node[]} */
      __publicField(this, "nodes", []);
      /** @type {Slot[]} */
      __publicField(this, "slots", []);
      /** @type {Set<string>} */
      __publicField(this, "readerNames", /* @__PURE__ */ new Set());
      /** @type {Set<string>} */
      __publicField(this, "readerPaths", /* @__PURE__ */ new Set());
      /** @type {ItemBinder[]} the `using`, `where` and `field` binding `self` around the expression being compiled, innermost last */
      __publicField(this, "bindings", []);
      this.sources = sources;
      this.hooks = {
        names: this.readerNames,
        paths: this.readerPaths,
        expression: (raw, path, position) => compileExpr(raw, position, path, this),
        item: (fn) => {
          const binder = {};
          return within(this, binder, () => fn(binder));
        }
      };
    }
    /** The innermost `using`, `where` or `field` enclosing the expression being compiled. */
    get itemBinder() {
      return this.bindings[this.bindings.length - 1];
    }
  };
  function within(scope, binder, fn) {
    scope.bindings.push(binder);
    try {
      return fn();
    } finally {
      scope.bindings.pop();
    }
  }
  function makeNode(scope, fields) {
    const node = (
      /** @type {Node} */
      fields
    );
    scope.nodes.push(node);
    return node;
  }
  function compileBody(raw, position, path, scope) {
    if (!isArray(raw)) return compileExpr(raw, position, path, scope);
    const elements = raw.map((element, i) => compileExpr(element, i === raw.length - 1 ? position : "value", `${path}.${i}`, scope));
    return makeNode(scope, { kind: "sequence", elements, path, position });
  }
  function compileExpr(raw, position, path, scope) {
    if (isScalar(raw)) {
      return makeNode(scope, { kind: "literal", value: raw, path, position });
    }
    if (isArray(raw)) {
      throw new ConfigParseError(path, 'an array is not an expression: `{"expr": [...]}` gives a list, and `{"any": [...]}` an OR');
    }
    if (!isPlainObject(raw)) throw new ConfigParseError(path, "expected an expression");
    const keys = objectKeys(raw);
    if (keys.some((key2) => ACTION_KEYS.has(key2))) return compileActions(raw, keys, position, path, scope);
    const expressionKeys = [];
    for (const key2 of keys) {
      if (EXPRESSION_KEYS.has(key2)) expressionKeys.push(key2);
      else if (BRANCH_KEYS.has(key2)) {
        if (raw.if === void 0) throw new ConfigParseError(`${path}.${key2}`, `'${key2}' sits beside 'if' only`);
      } else if (!MODIFIER_KEYS.has(key2)) throw new ConfigParseError(`${path}.${key2}`, `unknown expression key '${key2}'`);
    }
    const [key, ...others] = expressionKeys;
    if (key === void 0 || others.length > 0) {
      const found = key === void 0 ? "none" : `${expressionKeys.join(", ")}: \`{"all": [...]}\` ANDs several`;
      throw new ConfigParseError(path, `an object takes one expression key, and this one has ${found}`);
    }
    const hasIs = raw.is !== void 0;
    const hasUsing = raw.using !== void 0;
    const valuePosition = hasIs ? "value" : position;
    const keyPosition = hasUsing ? "value" : valuePosition;
    let node = key === "if" ? compileIf(raw, keyPosition, path, scope) : compileKey(key, raw[key], keyPosition, `${path}.${key}`, scope);
    if (hasUsing) node = compileUsing(raw.using, node, valuePosition, path, scope);
    if (hasIs) {
      node.is = compilePredicate(raw.is, "value", `${path}.is`, scope.hooks);
      if (position !== "boolean") return makeNode(scope, { kind: "expr", operand: node, path, position });
    }
    return node;
  }
  function compileActions(raw, keys, position, path, scope) {
    const other = keys.find((key) => !ACTION_KEYS.has(key));
    if (other !== void 0) {
      throw new ConfigParseError(
        `${path}.${other}`,
        `an action sits beside no expression key or modifier, and '${other}' is not an action`
      );
    }
    const actions = [];
    for (const key of keys) {
      const actionPath = `${path}.${key}`;
      if (key === "define") actions.push(...compileDefine(raw.define, actionPath, scope));
      else actions.push(compileAction(
        /** @type {'fireEvent' | 'breakageReportData'} */
        key,
        raw[key],
        actionPath,
        scope
      ));
    }
    const node = actions.length === 1 ? actions[0] : makeNode(scope, { kind: "sequence", elements: actions, path, position });
    node.position = position;
    return node;
  }
  function compileDefine(raw, path, scope) {
    if (!isPlainObject(raw)) throw new ConfigParseError(path, "`define` takes an object of names");
    return objectKeys(raw).map((name) => {
      const namePath = `${path}.${name}`;
      const value = compileExpr(raw[name], "value", namePath, scope);
      return makeNode(scope, { kind: "define", name, value, path: namePath, position: "value" });
    });
  }
  function compileAction(key, raw, path, scope) {
    if (!isPlainObject(raw)) throw new ConfigParseError(path, `\`${key}\` takes an object`);
    rejectUnknownKeys(raw, key === "fireEvent" ? ["type", "data"] : ["data"], path);
    if (key === "fireEvent" && typeof raw.type !== "string") throw new ConfigParseError(`${path}.type`, "`type` takes a string");
    const data = raw.data === void 0 ? void 0 : compilePayload(raw.data, `${path}.data`, scope);
    return makeNode(scope, { kind: key, ...key === "fireEvent" && { type: raw.type }, ...data && { data }, path, position: "value" });
  }
  function compileKey(key, body, position, path, scope) {
    switch (key) {
      case "element":
      case "text":
      case "api":
        return compileSource(key, body, position, path, scope);
      case "self":
        return compileSelf(body, position, path, scope);
      case "expr": {
        if (isArray(body)) {
          const entries = body.map((raw, i) => compileExpr(raw, "value", `${path}.${i}`, scope));
          return makeNode(scope, { kind: "list", entries, path, position });
        }
        const operandIs = isPlainObject(body) && body.is !== void 0;
        const operand = compileExpr(body, operandIs ? "boolean" : position, path, scope);
        return makeNode(scope, { kind: "expr", operand, path, position });
      }
      case "only": {
        const operand = compileExpr(body, "list", path, scope);
        return makeNode(scope, { kind: "only", operand, path, position });
      }
      case "sum":
      case "mul": {
        const operands = asArray(body).map((raw, i) => {
          const operand = compileExpr(raw, "number", isArray(body) ? `${path}.${i}` : path, scope);
          scope.slots.push({ node: operand, single: "number" });
          return operand;
        });
        return makeNode(scope, { kind: key, operands, path, position });
      }
      case "div": {
        if (!isArray(body) || body.length !== 2) throw new ConfigParseError(path, `'div' takes two operands`);
        const operands = body.map((raw, i) => compileExpr(raw, "number", `${path}.${i}`, scope));
        return makeNode(scope, { kind: key, operands, path, position });
      }
      case "any":
      case "all":
      case "none": {
        const operands = asArray(body).map((raw, i) => {
          const operand = compileExpr(raw, "boolean", isArray(body) ? `${path}.${i}` : path, scope);
          if (!operand.is) scope.slots.push({ node: operand, single: "boolean" });
          return operand;
        });
        return makeNode(scope, { kind: key, operands, path, position });
      }
      case "ref":
        if (typeof body !== "string") throw new ConfigParseError(path, "`ref` takes a name");
        return makeNode(scope, { kind: "ref", name: body, path, position });
      default:
        throw new ConfigParseError(path, `unknown expression key '${key}'`);
    }
  }
  function compileIf(raw, position, path, scope) {
    const ifPath = `${path}.if`;
    if (raw.then === void 0) throw new ConfigParseError(ifPath, `'if' needs 'then'`);
    const test2 = compileExpr(raw.if, "boolean", ifPath, scope);
    const then = compileBody(raw.then, position, `${path}.then`, scope);
    const otherwise = raw.else === void 0 ? void 0 : compileBody(raw.else, position, `${path}.else`, scope);
    return makeNode(scope, { kind: "if", test: test2, then, ...otherwise && { else: otherwise }, path: ifPath, position });
  }
  function compileUsing(raw, root, position, path, scope) {
    const usingPath = `${path}.using`;
    if (isPlainObject(raw) && objectKeys(raw).length === 0) throw new ConfigParseError(usingPath, "`using` needs `path` or an expression");
    const binder = {};
    const operand = within(scope, binder, () => {
      if (!isExpressionObject(raw)) return compileSelf(raw, position, usingPath, scope, "using");
      return compileExpr(raw, raw.is !== void 0 ? "boolean" : position, usingPath, scope);
    });
    return makeNode(scope, { kind: "using", root, operand, binds: binder, path: usingPath, position });
  }
  function compileSelf(raw, position, path, scope, key = "self") {
    const binder = scope.itemBinder;
    if (!binder) throw new ConfigParseError(path, "`self` reads from `using`, `where` or `field`, and none encloses it");
    binder.readsSelf = true;
    const root = makeNode(scope, { kind: "item", binder, path: "", position: "value" });
    if (isPlainObject(raw) && objectKeys(raw).length === 0) {
      return makeNode(scope, { kind: "expr", operand: root, path, position });
    }
    if (raw === "length" || isPlainObject(raw) && raw.path === "length" && objectKeys(raw).length === 1) {
      scope.readerNames.add("length");
      return makeNode(scope, { kind: "length", operand: root, path, position });
    }
    const source = scope.sources.api;
    const parsed = source.parse(raw, path, scope.hooks, key === "using" ? "using" : "self");
    parsed.root = root;
    const withField = parsed.field !== void 0;
    return makeNode(scope, { kind: "source", source, bodies: [parsed], withField, leaf: false, path, position });
  }
  function compileSource(key, body, position, path, scope) {
    const source = scope.sources[key];
    if (key === "api" && isArray(body)) throw new ConfigParseError(path, "`api` takes one body");
    const bodies = asArray(body).map((raw, i) => source.parse(raw, isArray(body) ? `${path}.${i}` : path, scope.hooks));
    const withField = bodies.some(hasField);
    const leaf = key === "text" || key === "element" && !withField;
    return makeNode(scope, { kind: "source", source, bodies, withField, leaf, path, position });
  }
  function hasField(body) {
    return "field" in body && body.field !== void 0;
  }
  function compilePayload(raw, path, scope) {
    if (!isPlainObject(raw)) throw new ConfigParseError(path, "`data` takes an object");
    return objectKeys(raw).map((key) => {
      const fieldPath = `${path}.${key}`;
      if (!NAME_PATTERN2.test(key) || key === "nativeData") throw new ConfigParseError(fieldPath, `invalid payload key '${key}'`);
      const spec = raw[key];
      if (!isPlainObject(spec)) throw new ConfigParseError(fieldPath, "a payload field takes an object");
      rejectUnknownKeys(spec, ["value", "when", "buckets"], fieldPath);
      if (spec.value === void 0) throw new ConfigParseError(fieldPath, "a payload field needs `value`");
      const value = compileExpr(spec.value, "value", `${fieldPath}.value`, scope);
      const field = { key, path: fieldPath, value };
      if (spec.when !== void 0) field.when = compilePredicate(spec.when, "value", `${fieldPath}.when`, scope.hooks);
      if (spec.buckets !== void 0) {
        const buckets = (
          /** @type {Array<{ name: string, is: unknown }>} */
          spec.buckets
        );
        field.buckets = buckets.map(({ name, is }, i) => {
          const path2 = `${fieldPath}.buckets.${i}.is`;
          return { name, is: compilePredicate(is, "value", path2, scope.hooks), path: path2 };
        });
      }
      return field;
    });
  }
  var DETECTOR_KEYS = ["state", "triggers", "match", "actions"];
  function compileDetector(config, sources) {
    if (!isPlainObject(config)) throw new ConfigParseError("detector", "a detector takes an object");
    rejectUnknownKeys(config, DETECTOR_KEYS, "detector");
    if (config.actions === void 0) throw new ConfigParseError("actions", "a detector needs `actions`");
    const scope = new Scope(sources);
    const match = config.match === void 0 ? void 0 : compileExpr(config.match, "boolean", "match", scope);
    const actions = compileBody(config.actions, "value", "actions", scope);
    finish(scope);
    return { ...match && { match }, actions, names: scope.readerNames, paths: scope.readerPaths };
  }

  // src/features/web-detection/compile/detector-config.js
  var DEFAULT_RUN_CONDITIONS = (
    /** @type {import('../../../config-feature.js').ConditionBlock[]} */
    [
      {
        context: { top: true }
      }
    ]
  );
  function normalizeDetector(config) {
    return {
      // Detectors are enabled by default
      state: config.state ?? "enabled",
      raw: config,
      triggers: {
        // breakageReport: enabled by default - detectors participate in breakage report flow
        breakageReport: {
          state: config.triggers?.breakageReport?.state ?? "enabled",
          runConditions: (
            /** @type {ConditionBlockOrArray} */
            config.triggers?.breakageReport?.runConditions ?? DEFAULT_RUN_CONDITIONS
          )
        },
        // auto: disabled by default - detectors must opt in to automatic execution
        auto: {
          state: config.triggers?.auto?.state ?? "disabled",
          runConditions: (
            /** @type {ConditionBlockOrArray} */
            config.triggers?.auto?.runConditions ?? DEFAULT_RUN_CONDITIONS
          ),
          when: { intervalMs: intervalsOf(config.triggers?.auto?.when) }
        }
      }
    };
  }
  function intervalsOf(when) {
    const intervals = isPlainObject(when) ? when.intervalMs : void 0;
    return isArray(intervals) ? intervals.filter((interval) => typeof interval === "number") : [];
  }
  function compileDetectorConfig(config, global) {
    try {
      return compileDetector(config.raw, pageSources(global));
    } catch (e) {
      return { error: thrownMessage(e) };
    }
  }
  function parseDetectors(detectorsConfig) {
    const detectors = {};
    if (!detectorsConfig) {
      return detectors;
    }
    for (const [groupName, groupConfig] of Object.entries(detectorsConfig)) {
      if (!isPlainObject(groupConfig)) {
        continue;
      }
      const groupDetectors = {};
      for (const [detectorId, detectorConfig] of Object.entries(groupConfig)) {
        if (!isPlainObject(detectorConfig)) {
          continue;
        }
        groupDetectors[detectorId] = normalizeDetector(detectorConfig);
      }
      detectors[groupName] = groupDetectors;
    }
    return detectors;
  }

  // src/features/web-detection/evaluate/breakage-entries.js
  var _records;
  var BreakageEntries = class {
    constructor() {
      /** @type {Map<string, EntryRecord>} by `groupName.detectorId` */
      __privateAdd(this, _records, /* @__PURE__ */ new Map());
    }
    /**
     * @param {string} detectorId
     * @returns {EntryRecord}
     */
    _recordOf(detectorId) {
      return getOrCreate(__privateGet(this, _records), detectorId, () => ({ written: false, data: {}, errors: /* @__PURE__ */ new Map() }));
    }
    /**
     * A `breakageReportData` write. A key takes its most recent value, and a key the write omits keeps
     * its value.
     *
     * @param {string} detectorId
     * @param {PayloadData} data
     */
    write(detectorId, data) {
      const record = this._recordOf(detectorId);
      record.written = true;
      for (const key of objectKeys(data)) record.data[key] = data[key];
    }
    /**
     * A failure that ended a run, kept as the latest at its path.
     *
     * @param {string} detectorId
     * @param {string} path - the config path of the expression the failure arose at, or `run`
     * @param {RunFailure} failure
     */
    fail(detectorId, path, failure) {
      this._recordOf(detectorId).errors.set(path, failure);
    }
    /**
     * The detector's breakage entry, or `undefined` when it has not written and no failure is recorded.
     * A detector with no `match` writes its data but is never `detected`.
     *
     * @param {string} detectorId
     * @param {boolean} done - whether the detector's `match` has held
     * @returns {BreakageEntry | undefined}
     */
    entry(detectorId, done) {
      const record = __privateGet(this, _records).get(detectorId);
      if (!record) return void 0;
      const entry = { detectorId };
      if (record.written && done) entry.detected = true;
      if (objectKeys(record.data).length > 0) entry.data = { ...record.data };
      if (record.errors.size > 0) {
        const errors = {};
        for (const [path, failure] of record.errors) errors[path] = failure;
        entry.errors = errors;
      }
      return entry;
    }
  };
  _records = new WeakMap();

  // src/features/web-detection/evaluate/evaluate.js
  function boundValue(binder, ctx) {
    if (!ctx.frames.has(binder)) throw new DetectionError("`self` read outside the `using`, `where` or `field` it is bound by");
    return ctx.frames.get(binder);
  }
  function evaluateOccurrence(node, ctx) {
    const value = evaluate(node, node.position, ctx);
    const is = node.is;
    if (!is) return value;
    try {
      const held = testPredicate(is, forPredicate(value, is), ctx);
      return isFailure(held) ? held.at(`${node.path}.is`) : held;
    } catch (e) {
      throw atPath(e, node.path, ctx);
    }
  }
  function evaluate(node, position, ctx) {
    try {
      let result;
      switch (node.kind) {
        case "ref":
          result = positioned((node.name.startsWith("this.") ? ctx.detectorNames : ctx.runNames).get(node.name), position);
          break;
        case "expr":
          result = node.operand.is ? evaluateOccurrence(node.operand, ctx) : evaluate(node.operand, position, ctx);
          break;
        case "using":
          result = computeUsing(node, position, ctx);
          break;
        case "source":
          result = readSource(node, position, ctx);
          break;
        case "item":
          result = boundValue(node.binder, ctx);
          break;
        case "literal":
          result = node.value;
          break;
        case "list":
          result = evaluateArgs(node.entries, ctx);
          break;
        case "length":
          result = computeLength(node, ctx);
          break;
        case "only":
          result = computeOnly(node, ctx);
          break;
        case "sum":
        case "mul":
        case "div":
          result = computeArithmetic(node, ctx);
          break;
        case "any":
        case "all":
        case "none":
          result = computeLogic(node, ctx);
          break;
        case "if":
          result = computeIf(node, position, ctx);
          break;
        case "sequence":
          result = computeSequence(node, position, ctx);
          break;
        case "define":
        case "fireEvent":
        case "breakageReportData":
          result = runAction(node, ctx);
          break;
      }
      if (isFailure(result)) return result.at(node.path);
      return checkType(result, position)?.at(node.path) ?? result;
    } catch (e) {
      throw atPath(e, node.path, ctx);
    }
  }
  function atPath(error, path, ctx) {
    const at = errorPath(error, path);
    ctx.errorAt ??= { path: at, message: thrownMessage(error) };
    return error;
  }
  function checkType(value, position) {
    if (position === "number" && typeof value !== "number") return mismatch(`expected a number, got ${typeName(value)}`);
    if (position === "boolean" && typeof value !== "boolean") return mismatch(`expected a boolean, got ${typeName(value)}`);
    return void 0;
  }
  function positioned(value, position) {
    if (!isItemBuffer(value)) return value;
    if (position === "boolean") return presence(value);
    if (position === "number") return single(value);
    return value;
  }
  function computeUsing(node, position, ctx) {
    const value = evaluate(node.root, node.root.position, ctx);
    if (isFailure(value)) return value;
    const operand = node.operand;
    return ctx.bind(node.binds, value, () => operand.is ? evaluateOccurrence(operand, ctx) : evaluate(operand, position, ctx));
  }
  function readSource(node, position, ctx) {
    const value = node.source.read(node.bodies, ctx);
    if (isItemBuffer(value)) value.leaf = node.leaf;
    return positioned(value, position);
  }
  function single(buffer) {
    const failure = buffer.pull(2);
    if (failure) return failure;
    if (buffer.values.length !== 1) {
      return mismatch(`a list where one value is needed holds ${buffer.values.length === 0 ? "no item" : "several items"}`);
    }
    return buffer.values[0];
  }
  function forPredicate(value, predicate) {
    if (!isItemBuffer(value)) return value;
    return predicate.scalar ? single(value) : allItems(value);
  }
  function presence(buffer) {
    if (!buffer.started) {
      const any = buffer.shortcuts.hasAny?.();
      if (any !== void 0) return any;
    }
    return buffer.pull(1) ?? buffer.values.length > 0;
  }
  function listOf(value, operator, ctx) {
    return asList(value, ctx) ?? mismatch(`'${operator}' takes a list, got ${typeName(value)}`);
  }
  function readList(operand, operator, ctx) {
    const value = evaluate(operand, operand.position, ctx);
    if (isFailure(value)) return value;
    return listOf(value, operator, ctx);
  }
  function allItems(buffer) {
    return buffer.pull(Infinity) ?? buffer.values;
  }
  function expectNumber(value, operator) {
    return typeof value === "number" ? value : mismatch(`'${operator}' takes numbers, got ${typeName(value)}`);
  }
  function expectBoolean2(value, operator) {
    return typeof value === "boolean" ? value : mismatch(`'${operator}' takes booleans, got ${typeName(value)}`);
  }
  function computeOnly(node, ctx) {
    const buffer = readList(node.operand, node.kind, ctx);
    if (isFailure(buffer)) return buffer;
    const failure = buffer.pull(2);
    if (failure) return failure;
    const values = buffer.values;
    if (values.length === 0) return mismatch(`'only' over no items`);
    if (values.length > 1) return mismatch(`'only' over several items`);
    return values[0];
  }
  function computeIf(node, position, ctx) {
    const test2 = evaluateOccurrence(node.test, ctx);
    if (isFailure(test2)) return test2;
    const branch = test2 ? node.then : node.else;
    return branch ? evaluateResult(branch, position, ctx) : void 0;
  }
  function computeSequence(node, position, ctx) {
    let value;
    const last2 = node.elements[node.elements.length - 1];
    for (const element of node.elements) {
      value = element === last2 ? evaluateResult(element, position, ctx) : evaluateOccurrence(element, ctx);
      if (isFailure(value)) return value;
    }
    return value;
  }
  function evaluateResult(node, position, ctx) {
    return position === "spread" && !node.is ? evaluate(node, "spread", ctx) : evaluateOccurrence(node, ctx);
  }
  function runAction(node, ctx) {
    try {
      const failure = applyAction(node, ctx);
      ctx.outcomes[node.path] = failure ? "aborted" : "ran";
      return failure;
    } catch (e) {
      ctx.outcomes[node.path] = "error";
      throw e;
    }
  }
  function applyAction(node, ctx) {
    if (node.kind === "define") {
      const value = evaluate(node.value, node.value.position, ctx);
      if (isFailure(value)) return value;
      if (isItemBuffer(value)) {
        const failure = value.pull(Infinity);
        if (failure) return failure.at(node.value.path);
      }
      (node.name.startsWith("this.") ? ctx.detectorNames : ctx.runNames).set(node.name, value);
      if (isScalar(value)) ctx.measured[node.name] = value;
      return void 0;
    }
    const data = node.data && evaluatePayload(node.data, ctx);
    if (isFailure(data)) return data;
    if (node.kind === "fireEvent") ctx.sink.fireEvent(node.type, data);
    else ctx.sink.breakageReportData(data ?? {});
    return void 0;
  }
  function computeLength(node, ctx) {
    const value = evaluate(node.operand, node.operand.position, ctx);
    if (isFailure(value)) return value;
    if (!isItemBuffer(value)) return readPath(ctx.reader, value, ["length"], void 0);
    if (!value.started) {
      const count = value.shortcuts.count?.();
      if (count !== void 0) return count;
    }
    return value.pull(Infinity) ?? value.values.length;
  }
  function readSpread(operand, ctx) {
    const value = operand.position === "spread" ? evaluate(operand, "spread", ctx) : evaluateOccurrence(operand, ctx);
    if (isFailure(value)) return value;
    if (operand.position !== "spread") return { value };
    if (isItemBuffer(value) && value.leaf && operand.single === "boolean") {
      const held = presence(value);
      return isFailure(held) ? held.at(operand.path) : { value: held };
    }
    if (isItemBuffer(value)) return { list: value };
    const members = listMembers(value, ctx);
    if (isFailure(members)) return members.at(operand.path);
    return members ? { list: new ItemBuffer(members) } : { value };
  }
  function computeArithmetic(node, ctx) {
    const values = [];
    for (const operand of node.operands) {
      const spread = readSpread(operand, ctx);
      if (isFailure(spread)) return spread;
      const items = "list" in spread ? allItems(spread.list) : [spread.value];
      if (isFailure(items)) return items;
      for (const value of items) {
        const number = expectNumber(value, node.kind);
        if (isFailure(number)) return number.at(operand.path);
        values.push(number);
      }
    }
    switch (node.kind) {
      case "sum":
        return values.reduce((a2, b2) => a2 + b2, 0);
      case "mul":
        return values.reduce((a2, b2) => a2 * b2, 1);
      case "div":
        return (
          /** @type {number} */
          values[0] / /** @type {number} */
          values[1]
        );
    }
  }
  function computeLogic(node, ctx) {
    const [decider, decided] = decides(node.kind);
    let result = !decided;
    for (const operand of node.operands) {
      const spread = readSpread(operand, ctx);
      if (isFailure(spread)) return spread;
      const items = "list" in spread ? allItems(spread.list) : [spread.value];
      if (isFailure(items)) return items.at(operand.path);
      for (const item of items) {
        const value = expectBoolean2(item, node.kind);
        if (isFailure(value)) return value.at(operand.path);
        if (value === decider) result = decided;
      }
    }
    return result;
  }
  var OMIT = /* @__PURE__ */ Symbol("omit");
  function evaluatePayload(fields, ctx) {
    const data = {};
    for (const field of fields) {
      let value;
      try {
        value = payloadValue(field, ctx);
      } catch (e) {
        throw atPath(e, `${field.path}.value`, ctx);
      }
      if (isFailure(value)) return value;
      if (value !== OMIT) data[field.key] = value;
    }
    return data;
  }
  function payloadValue(field, ctx) {
    const value = evaluateOccurrence(field.value, ctx);
    const test2 = (predicate, path) => {
      const held = testPredicate(predicate, forPredicate(value, predicate), ctx);
      return isFailure(held) ? held.at(path) : held;
    };
    if (field.when) {
      const held = test2(field.when, `${field.path}.when`);
      if (isFailure(held)) return held;
      if (held !== true) return OMIT;
    }
    if (field.buckets) {
      for (const bucket of field.buckets) {
        const held = test2(bucket.is, bucket.path);
        if (isFailure(held)) return held;
        if (held) return bucket.name;
      }
      return isFailure(value) ? value : OMIT;
    }
    if (isFailure(value)) return value;
    return payloadJson(value, `${field.path}.value`);
  }
  function payloadJson(value, path) {
    const items = isItemBuffer(value) ? allItems(value) : value;
    if (isFailure(items)) return items.at(path);
    try {
      const json = JSONstringify(items);
      return json === void 0 ? OMIT : JSONparse(json);
    } catch (e) {
      return thrownFailure(e).at(path);
    }
  }

  // src/features/web-detection/evaluate/task-read-cache.js
  var _byNode;
  var TaskReadCache = class {
    constructor() {
      /** @type {Map<object, Map<string, unknown>>} */
      __privateAdd(this, _byNode, /* @__PURE__ */ new Map());
    }
    /**
     * @template T
     * @param {object} node
     * @param {string} key
     * @param {() => T} compute - a throw keeps nothing, so each reader throws in turn
     * @returns {T}
     */
    of(node, key, compute) {
      const values = getOrCreate(__privateGet(this, _byNode), node, newMap);
      if (values.has(key)) return (
        /** @type {T} */
        values.get(key)
      );
      const value = compute();
      values.set(key, value);
      return value;
    }
  };
  _byNode = new WeakMap();

  // src/features/web-detection/evaluate/context.js
  var NO_SINK = { fireEvent() {
  }, breakageReportData() {
  } };
  var EvaluationContext = class {
    /**
     * @param {Reader} reader
     * @param {Map<string, unknown>} [detectorNames] - the detector's names, which outlive the run
     * @param {TaskReads} [task] - the page reads shared with the other detectors of the task
     * @param {ActionSink} [sink] - where `fireEvent` and `breakageReportData` send, as each runs
     */
    constructor(reader, detectorNames = /* @__PURE__ */ new Map(), task = new TaskReadCache(), sink = NO_SINK) {
      /** @type {Map<string, unknown>} the run names `define` has bound */
      __publicField(this, "runNames", /* @__PURE__ */ new Map());
      /** @type {Record<string, unknown>} scalar values bound, by name, for the debug notification */
      __publicField(this, "measured", {});
      /** @type {Record<string, ActionOutcome>} each action evaluated, by config path */
      __publicField(this, "outcomes", {});
      /** @type {{ path: string, message: string } | undefined} the innermost expression an error was thrown from */
      __publicField(this, "errorAt");
      /** @type {Map<ItemBinder, unknown>} the value each `using`, `where` and `field` is binding */
      __publicField(this, "frames", /* @__PURE__ */ new Map());
      this.reader = reader;
      reader.beginRun();
      this.detectorNames = detectorNames;
      this.task = task;
      this.sink = sink;
    }
    /**
     * @param {Node} operand - a compiled operand of `eq` or a comparison, in value position. A selected
     * list gives its one item
     * @returns {unknown}
     */
    operand(operand) {
      const value = evaluate(operand, operand.position, this);
      return isItemBuffer(value) ? single(value) : value;
    }
    /**
     * @param {Node} expression - a compiled expression, read in the position it was compiled for
     * @returns {unknown}
     */
    read(expression) {
      return evaluate(expression, expression.position, this);
    }
    /**
     * @param {Node} expression - a compiled expression in boolean position, such as one in `where`
     * @returns {boolean | Failure} the boolean, with `is` the one its predicate gives
     */
    test(expression) {
      return (
        /** @type {boolean | Failure} */
        evaluateOccurrence(expression, this)
      );
    }
    /**
     * @param {Node} expression - a compiled `args` expression in value position
     * @returns {unknown} the value, with a selected list as a new array of its items, or a `Failure`
     */
    arg(expression) {
      const value = this.read(expression);
      if (!isItemBuffer(value)) return value;
      const items = allItems(value);
      if (isFailure(items)) return items;
      const array = [];
      for (let i = 0; i < items.length; i++) array.push(items[i]);
      return array;
    }
    /**
     * @param {unknown} value - a value read, such as an operand of `in`
     * @returns {unknown[] | Failure | undefined} the items of a list, or `undefined` for any other value
     */
    items(value) {
      const list = asList(value, this);
      return list && allItems(list);
    }
    /**
     * Run `fn` with `self` of a `using`, `where` or `field` bound to `value`. A binder no expression
     * inside reads `self` of binds nothing.
     *
     * @template T
     * @param {ItemBinder} binder
     * @param {unknown} value
     * @param {() => T} fn
     * @returns {T}
     */
    bind(binder, value, fn) {
      if (!binder.readsSelf) return fn();
      const bound = this.frames.has(binder);
      const previous = this.frames.get(binder);
      this.frames.set(binder, value);
      try {
        return fn();
      } finally {
        if (bound) this.frames.set(binder, previous);
        else this.frames.delete(binder);
      }
    }
  };

  // src/features/web-detection/evaluate/native-reader.js
  var _global, _holders, _keys, _nodePrototype, _records2;
  var NativeReader = class {
    /**
     * @param {object} global - the global object to capture from
     * @param {Iterable<string>} [names] - every name config reads or calls
     * @param {Iterable<string>} [paths] - every path config reads from the global, up to the method it calls
     * @param {object} [nodePrototype] - the global's `Node.prototype`, which `isNode` tests against
     */
    constructor(global, names = [], paths = [], nodePrototype = NodePrototype) {
      /** @type {object} */
      __privateAdd(this, _global);
      /** @type {Map<object, Map<PropertyKey, CapturedRecord>>} each holder's records */
      __privateAdd(this, _holders, /* @__PURE__ */ new Map());
      /** @type {Set<PropertyKey>} every key captured */
      __privateAdd(this, _keys, /* @__PURE__ */ new Set([Symbol.iterator]));
      /** @type {object | undefined} */
      __privateAdd(this, _nodePrototype);
      /**
       * Per key, the record found walking up from a prototype, or `null` for none. A page can change a
       * prototype's chain between runs, so it is kept for one run.
       *
       * @type {Map<PropertyKey, Map<object, CapturedRecord | null>>}
       */
      __privateAdd(this, _records2, /* @__PURE__ */ new Map());
      __privateSet(this, _global, global);
      __privateSet(this, _nodePrototype, nodePrototype);
      this.capture(names, paths);
    }
    /**
     * Capture more names, and the holders more paths reach. A name already captured keeps its record,
     * and a getter or method a page replaced since construction is captured as it now stands. A path is
     * read through the getters already captured.
     *
     * @param {Iterable<PropertyKey>} keys
     * @param {Iterable<string>} [paths]
     */
    capture(keys, paths = []) {
      const added = [];
      for (const key of keys) {
        if (__privateGet(this, _keys).has(key)) continue;
        __privateGet(this, _keys).add(key);
        added.push(key);
      }
      if (added.length > 0) {
        this._addGlobal();
        __privateGet(this, _holders).forEach((records, holder) => captureOn(holder, records, added));
      }
      for (const path of paths) {
        this._addGlobal();
        this._reach(path);
      }
      __privateGet(this, _records2).clear();
    }
    /** Add the global object and its prototype chain as holders. */
    _addGlobal() {
      if (__privateGet(this, _holders).has(__privateGet(this, _global))) return;
      this._addHolder(__privateGet(this, _global));
      this._addChain(__privateGet(this, _global));
    }
    /**
     * Add the holders a path reaches, reading it from the global one name at a time through the
     * getters captured so far. A name that reads `null`, `undefined` or a failure ends it.
     *
     * @param {string} path
     */
    _reach(path) {
      const global = __privateGet(this, _global);
      let current = global;
      try {
        for (const [i, name] of path.split(".").entries()) {
          if (i === 0) {
            const value = tryOwnDescriptor(global, name)?.value;
            if (typeof value === "object" && value !== null && value !== global || typeof value === "function") {
              this._addHolder(value);
              const prototype = typeof value === "function" ? tryOwnDescriptor(value, "prototype")?.value : void 0;
              if ((typeof prototype === "object" || typeof prototype === "function") && prototype !== null) {
                this._addHolder(prototype);
                this._addChain(prototype);
              }
            }
          }
          current = this._peek(current, name);
          if (current === null || current === void 0 || isFailure(current)) return;
          this._addChain(current);
        }
      } catch {
      }
    }
    /**
     * Read one name of a path at capture: through its captured getter or value as `read` does, else a
     * data property on the target's chain. A getter nothing captured is not called.
     *
     * @param {unknown} target - any value but `null` and `undefined`
     * @param {string} name
     * @returns {unknown} the value, or a `Failure`
     */
    _peek(target, name) {
      if (this._captured(target, name)) return this.read(target, name);
      const found = this._find(target, name);
      return found && !isFailure(found) && "value" in found ? found.value : void 0;
    }
    /**
     * Add a holder, with the records of every key captured.
     *
     * @param {object} holder
     */
    _addHolder(holder) {
      if (__privateGet(this, _holders).has(holder)) return;
      const records = /* @__PURE__ */ new Map();
      __privateGet(this, _holders).set(holder, records);
      captureOn(holder, records, __privateGet(this, _keys));
      __privateGet(this, _records2).clear();
    }
    /**
     * Add each prototype on a value's chain as a holder. A chain whose prototype is a holder is already
     * added above it.
     *
     * @param {unknown} value - any value but `null` and `undefined`
     */
    _addChain(value) {
      for (let current = getPrototypeOf(value); current !== null && !__privateGet(this, _holders).has(current); current = getPrototypeOf(current)) {
        this._addHolder(current);
      }
    }
    /** Start a run: records found from a prototype are looked up again. */
    beginRun() {
      __privateGet(this, _records2).clear();
    }
    /**
     * The captured record for a key on the target's chain: on the target itself when it is a holder,
     * else the one found walking up from its prototype.
     *
     * @param {unknown} target - any value but `null` and `undefined`
     * @param {PropertyKey} key
     * @returns {CapturedRecord | undefined}
     */
    _captured(target, key) {
      if (typeof target === "object" || typeof target === "function") {
        const own = __privateGet(this, _holders).get(
          /** @type {object} */
          target
        )?.get(key);
        if (own) return own;
      }
      const from = getPrototypeOf(target);
      if (from === null) return void 0;
      const byPrototype = getOrCreate(__privateGet(this, _records2), key, newMap);
      let record = byPrototype.get(from);
      if (record === void 0) {
        record = null;
        for (let current = from; current !== null; current = getPrototypeOf(current)) {
          const found = __privateGet(this, _holders).get(current)?.get(key);
          if (found) {
            record = found;
            break;
          }
        }
        byPrototype.set(from, record);
      }
      return record ?? void 0;
    }
    /**
     * The descriptor a captured record gives the target: the record's own for a getter, and for a
     * method when `method` holds. For any other value, the first own property from the target up to the
     * holder takes its place, read by descriptor. A getter there gives a failure, uncalled.
     *
     * @param {unknown} target - any value but `null` and `undefined`
     * @param {PropertyKey} key
     * @param {CapturedRecord} record - the record `_captured` gives for the target
     * @param {boolean} method - whether a captured function value is used whatever the target defines
     * @returns {PropertyDescriptor | Failure}
     */
    _resolve(target, key, record, method) {
      const descriptor = record.descriptor;
      if (!("value" in descriptor) || method && typeof descriptor.value === "function") return descriptor;
      let current = target;
      while (current !== null && current !== record.holder) {
        const own = getOwnPropertyDescriptor(current, key);
        if (own) return "value" in own ? own : new Failure("PageAccessor");
        current = getPrototypeOf(current);
      }
      return descriptor;
    }
    /**
     * The descriptor a call uses for a key on the target's chain: from the captured record, else the
     * property as it stands.
     *
     * @param {unknown} target - any value but `null` and `undefined`
     * @param {PropertyKey} key
     * @returns {PropertyDescriptor | Failure | undefined}
     */
    _find(target, key) {
      const record = this._captured(target, key);
      if (record) return this._resolve(target, key, record, true);
      let current = typeof target === "object" || typeof target === "function" ? target : getPrototypeOf(target);
      while (current !== null && current !== void 0) {
        const descriptor = getOwnPropertyDescriptor(current, key);
        if (descriptor) return descriptor;
        current = getPrototypeOf(current);
      }
      return void 0;
    }
    /**
     * The data value for a key on the target's chain, as `_find` gives it: for a method, the function.
     *
     * @param {unknown} target - any value but `null` and `undefined`
     * @param {PropertyKey} key
     * @returns {unknown}
     */
    _method(target, key) {
      const found = this._find(target, key);
      return found && !isFailure(found) && "value" in found ? found.value : void 0;
    }
    /**
     * Read one property, as JS reads it: a name present nowhere, or an accessor with no getter, reads
     * `undefined`. A getter that throws fails, and so does a page's Proxy trap that throws. A page getter
     * in place of a captured value fails with `PageAccessor`.
     *
     * @param {unknown} target - any value but `null` and `undefined`
     * @param {string} name
     * @returns {unknown} the value, or a `Failure`
     */
    read(target, name) {
      try {
        const record = this._captured(target, name);
        if (!record) {
          const start = typeof target === "object" || typeof target === "function" ? target : getPrototypeOf(target);
          return ReflectGet(
            /** @type {object} */
            start,
            name,
            target
          );
        }
        const descriptor = this._resolve(target, name, record, false);
        if (isFailure(descriptor)) return descriptor;
        if ("value" in descriptor) return descriptor.value;
        if (!descriptor.get) return void 0;
        return ReflectApply(descriptor.get, target, []);
      } catch (e) {
        return thrownFailure(e);
      }
    }
    /**
     * Call a method. A name whose value is not a function fails with `TypeError`, as the call throws in
     * JS. A method that throws fails, and so does a page's Proxy trap that throws.
     *
     * @param {unknown} target - any value but `null` and `undefined`
     * @param {string} name
     * @param {readonly unknown[]} args
     * @returns {unknown} the result, or a `Failure`
     */
    call(target, name, args) {
      try {
        const method = this._method(target, name);
        if (typeof method !== "function") return new Failure("TypeError");
        return ReflectApply(method, target, args);
      } catch (e) {
        return thrownFailure(e);
      }
    }
    /**
     * Whether a value is a DOM node: the global's `Node.prototype` is on its prototype chain. A page's
     * Proxy trap that throws fails.
     *
     * @param {unknown} target
     * @returns {boolean | Failure}
     */
    isNode(target) {
      try {
        return hasPrototype(target, __privateGet(this, _nodePrototype) ? [__privateGet(this, _nodePrototype)] : []);
      } catch (e) {
        return thrownFailure(e);
      }
    }
    /**
     * The iterator method of a value, when it has one. A page's Proxy trap that throws fails.
     *
     * @param {unknown} target
     * @returns {Function | undefined | Failure}
     */
    iteratorMethod(target) {
      if (target === null || target === void 0 || typeof target === "string") return void 0;
      try {
        const method = this._method(target, Symbol.iterator);
        return typeof method === "function" ? method : void 0;
      } catch (e) {
        return thrownFailure(e);
      }
    }
  };
  _global = new WeakMap();
  _holders = new WeakMap();
  _keys = new WeakMap();
  _nodePrototype = new WeakMap();
  _records2 = new WeakMap();
  function tryOwnDescriptor(target, key) {
    try {
      return getOwnPropertyDescriptor(target, key);
    } catch {
      return void 0;
    }
  }
  function captureOn(holder, records, keys) {
    const found = /* @__PURE__ */ new Map();
    try {
      for (const key of keys) {
        if (records.has(key)) continue;
        const descriptor = getOwnPropertyDescriptor(holder, key);
        if (descriptor) found.set(key, { holder, descriptor });
      }
    } catch {
      return;
    }
    found.forEach((record, key) => records.set(key, record));
  }
  function hasPrototype(target, prototypes) {
    if (prototypes.length === 0 || typeof target !== "object" || target === null) return false;
    for (let current = getPrototypeOf(target); current !== null; current = getPrototypeOf(current)) {
      if (prototypes.includes(current)) return true;
    }
    return false;
  }

  // src/features/web-detection/evaluate/run.js
  function createDetectorState() {
    return { names: /* @__PURE__ */ new Map(), done: false };
  }
  function runDetector(compiled, state, ctx) {
    const run = { actions: ctx.outcomes };
    if (compiled.match) {
      const matched = evaluatePart(compiled.match, ctx, run);
      run.match = matched === true || matched === "aborted" || matched === "error" ? matched : false;
      if (run.match !== true) return run;
      state.done = true;
    }
    evaluatePart(compiled.actions, ctx, run);
    return run;
  }
  function evaluatePart(node, ctx, run) {
    let path;
    let failure;
    try {
      const value = evaluateOccurrence(node, ctx);
      if (!isFailure(value)) return value;
      path = value.path ?? node.path;
      failure = "aborted";
      if (value.error) run.abortError = value.error;
    } catch (e) {
      path = ctx.errorAt?.path ?? node.path;
      failure = "error";
      run.error = thrownMessage(e);
    }
    run.failedAt = path;
    run.failure = failure;
    return failure;
  }
  function detectorNameScalars(state) {
    const values = {};
    for (const [name, value] of state.names) {
      if (isScalar(value)) values[name] = value;
    }
    return values;
  }

  // src/features/web-detection.js
  var _detectors2, _states, _compiled, _breakage, _autoDetectors, _timers, _detectorPerfEnabled, _reader, _parsedSettings;
  var WebDetection = class extends ContentFeature {
    constructor() {
      super(...arguments);
      /** @type {Record<string, Record<string, DetectorConfig>>} */
      __privateAdd(this, _detectors2, {});
      /** @type {Map<string, DetectorState>} each detector's state in the frame, by `groupName.detectorId` */
      __privateAdd(this, _states, /* @__PURE__ */ new Map());
      /** @type {Map<string, CompiledDetector | { error: string }>} each compiled detector, or its parse error, by `groupName.detectorId` */
      __privateAdd(this, _compiled, /* @__PURE__ */ new Map());
      /** each detector's breakage entry in the frame */
      __privateAdd(this, _breakage, new BreakageEntries());
      /** @type {Map<number, DetectorEntry[]>} the detectors the `auto` trigger runs at each interval */
      __privateAdd(this, _autoDetectors, /* @__PURE__ */ new Map());
      /** @type {Array<{ timer: ReturnType<typeof setTimeout>, detectors: DetectorEntry[] }>} */
      __privateAdd(this, _timers, []);
      __privateAdd(this, _detectorPerfEnabled, false);
      /** @type {NativeReader | undefined} */
      __privateAdd(this, _reader);
      /** @type {unknown} the feature settings object the detectors were parsed from */
      __privateAdd(this, _parsedSettings);
      __publicField(this, "_exposedMethods", this._declareExposedMethods(["runDetectors", "getBreakageReportData"]));
    }
    /**
     * Parse the detectors when the injected config has them. `webDetection` loads before every feature
     * but `cookie`, so the reader captures native getters and methods before any feature or page script
     * replaces them. A parse that throws is left to `init`: the extension loads with its embedded config
     * and inits with the live one, which may parse, so the feature stays loaded rather than falling to
     * the load loop's catch.
     */
    load() {
      try {
        this._parseDetectors();
      } catch {
        __privateSet(this, _parsedSettings, void 0);
      }
    }
    /**
     * Parse the detectors unless `load` parsed these settings, then schedule their automatic runs
     */
    init() {
      __privateSet(this, _detectorPerfEnabled, hasOwnProperty.call(this.featureSettings ?? {}, "detectorPerf"));
      this._parseDetectors();
      this._scheduleAutoRunDetectors();
    }
    /**
     * Parse the detectors, compile those a trigger runs in the frame, and capture the names they read
     * from the holders their paths reach. Detectors that read no name or path capture nothing. Settings
     * already parsed are skipped. Settings that differ from those parsed at `load` replace them, and the
     * reader adds the names and paths it lacks.
     */
    _parseDetectors() {
      const settings = this._getFeatureSettings();
      if (settings === void 0 || settings === __privateGet(this, _parsedSettings)) return;
      __privateSet(this, _parsedSettings, settings);
      __privateSet(this, _detectors2, parseDetectors(this.getFeatureSetting("detectors")));
      __privateGet(this, _compiled).clear();
      const names = /* @__PURE__ */ new Set();
      const paths = /* @__PURE__ */ new Set();
      for (const detector of this._eachDetector()) {
        if (!this._runsInFrame(detector.config)) continue;
        const compiled = this._compiledOf(detector);
        if ("error" in compiled) continue;
        compiled.names.forEach((name) => names.add(name));
        compiled.paths.forEach((path) => paths.add(path));
      }
      if (names.size === 0 && paths.size === 0) return;
      if (__privateGet(this, _reader)) __privateGet(this, _reader).capture(names, paths);
      else __privateSet(this, _reader, new NativeReader(globalThis, names, paths));
    }
    /**
     * Whether a trigger runs the detector in this frame. The state, platform and site a trigger tests
     * are fixed for the frame, so a detector no trigger runs when the detectors are parsed is never compiled.
     *
     * @param {DetectorConfig} config
     * @returns {boolean}
     */
    _runsInFrame(config) {
      return this._shouldRunDetector(config, { trigger: "breakageReport" }) || this._shouldRunDetector(config, { trigger: "auto" });
    }
    /**
     * The detector compiled, or its parse error. Each detector compiles once.
     *
     * @param {DetectorEntry} detector
     * @returns {CompiledDetector | { error: string }}
     */
    _compiledOf({ detectorId, config }) {
      return getOrCreate(__privateGet(this, _compiled), detectorId, () => this._compile(config));
    }
    /**
     * @param {DetectorConfig} config
     * @returns {CompiledDetector | { error: string }}
     */
    _compile(config) {
      return compileDetectorConfig(config, globalThis);
    }
    /**
     * Every configured detector, with its group and its full ID, `groupName.detectorId`.
     *
     * @returns {Generator<DetectorEntry>}
     */
    *_eachDetector() {
      for (const [groupName, group] of Object.entries(__privateGet(this, _detectors2))) {
        for (const [detectorId, config] of Object.entries(group)) yield { groupName, detectorId: `${groupName}.${detectorId}`, config };
      }
    }
    /**
     * @returns {NativeReader}
     */
    get _reader() {
      __privateGet(this, _reader) ?? __privateSet(this, _reader, new NativeReader(globalThis));
      return __privateGet(this, _reader);
    }
    /**
     * @param {string} fullDetectorId
     * @returns {DetectorState}
     */
    _stateOf(fullDetectorId) {
      return getOrCreate(__privateGet(this, _states), fullDetectorId, createDetectorState);
    }
    /**
     * Run one detector, unless it is done. Its actions send events and write its breakage entry as each
     * runs, and the failure that ends the run is recorded in the entry. A detector that failed to parse
     * records `parse` instead of running.
     *
     * @param {DetectorEntry} detector
     * @param {TriggerInfo} triggerInfo
     * @param {TaskReadCache} task - the page reads shared by the detectors run with it
     */
    _runDetector(detector, triggerInfo, task) {
      const { groupName, detectorId } = detector;
      const compiled = this._compiledOf(detector);
      const state = this._stateOf(detectorId);
      if (state.done) return;
      if ("error" in compiled) {
        __privateGet(this, _breakage).fail(detectorId, "parse", "error");
        return;
      }
      const events = [];
      const sink = {
        fireEvent: (type, data) => {
          events.push({ type, ...data && { data } });
          void this._executeFireEvent(type, data);
        },
        breakageReportData: (data) => __privateGet(this, _breakage).write(detectorId, data)
      };
      const ctx = new EvaluationContext(this._reader, state.names, task, sink);
      const run = () => runDetector(compiled, state, ctx);
      const result = __privateGet(this, _detectorPerfEnabled) ? timeDetector(this, groupName, run, detectorId, (r) => r.failure !== void 0) : run();
      if (result.failedAt !== void 0 && result.failure !== void 0) __privateGet(this, _breakage).fail(detectorId, result.failedAt, result.failure);
      if (state.done) this._cancelFinishedTimers();
      if (this.isDebug && triggerInfo.trigger === "auto" && result.match !== false) {
        try {
          this.messaging?.notify("webDetectionAutoRun", {
            detectorId,
            timestamp: Date.now(),
            ...result.match !== void 0 && { match: result.match },
            actions: result.actions,
            ...result.failedAt && { failedAt: result.failedAt },
            names: detectorNameScalars(state),
            measured: ctx.measured,
            events,
            ...result.abortError && { abortError: result.abortError },
            ...result.error && { error: result.error },
            ...ctx.errorAt && { errorAt: ctx.errorAt }
          });
        } catch {
        }
      }
    }
    /**
     * Schedule automatic detector execution based on configured intervals.
     */
    _scheduleAutoRunDetectors() {
      for (const detector of this._eachDetector()) {
        if (!this._shouldRunDetector(detector.config, { trigger: "auto" })) continue;
        for (const interval of detector.config.triggers.auto.when.intervalMs) {
          getOrCreate(__privateGet(this, _autoDetectors), interval, () => []).push(detector);
        }
      }
      for (const [interval, detectors] of __privateGet(this, _autoDetectors)) {
        const timer = setTimeout(() => this.runDetectors({ trigger: "auto", intervalMs: interval }), interval);
        __privateGet(this, _timers).push({ timer, detectors });
      }
    }
    /**
     * Cancel each pending timer whose detectors are all done.
     */
    _cancelFinishedTimers() {
      __privateSet(this, _timers, __privateGet(this, _timers).filter(({ timer, detectors }) => {
        if (!detectors.every(({ detectorId }) => __privateGet(this, _states).get(detectorId)?.done)) return true;
        clearTimeout(timer);
        return false;
      }));
    }
    /**
     * Fire a web event via webEvents.
     *
     * @param {string} type
     * @param {PayloadData} [data] - the `fireEvent` payload, when the action names one
     */
    async _executeFireEvent(type, data) {
      try {
        await this.callFeatureMethod("webEvents", "fireEvent", { type, ...data && { data } });
      } catch {
      }
    }
    /**
     * Check if a detector should be triggered.
     *
     * @param {DetectorConfig} config
     * @param {{ trigger: TriggerInfo['trigger'] }} triggerInfo
     * @returns {boolean}
     */
    _shouldRunDetector(config, { trigger }) {
      if (!this._isStateEnabled(config.state)) return false;
      const triggerSettings = config.triggers[trigger];
      if (!triggerSettings || !this._isStateEnabled(triggerSettings.state)) return false;
      if (!triggerSettings.runConditions) return true;
      try {
        return this._matchConditionalBlockOrArray(triggerSettings.runConditions);
      } catch {
        return false;
      }
    }
    /**
     * The detectors a trigger runs: for a breakage report, every detector its trigger enables; for an
     * `auto` timer, those scheduled at its interval.
     *
     * @param {TriggerInfo} triggerInfo
     * @returns {Iterable<DetectorEntry>}
     */
    _detectorsFor(triggerInfo) {
      if (triggerInfo.trigger === "auto") return __privateGet(this, _autoDetectors).get(triggerInfo.intervalMs) ?? [];
      return [...this._eachDetector()].filter((detector) => this._shouldRunDetector(detector.config, triggerInfo));
    }
    /**
     * Run every detector the trigger runs that is not done, sharing one task's page reads. A throw that
     * escapes a detector's run is recorded in its entry under `run`, and the other detectors still run.
     *
     * @param {TriggerInfo} triggerInfo
     */
    runDetectors(triggerInfo) {
      const task = new TaskReadCache();
      for (const detector of this._detectorsFor(triggerInfo)) {
        try {
          this._runDetector(detector, triggerInfo, task);
        } catch (e) {
          __privateGet(this, _breakage).fail(detector.detectorId, "run", "error");
          if (this.isDebug) {
            this.log.error(`Error running detector ${detector.detectorId}:`, e);
          }
        }
      }
    }
    /**
     * The breakage entries of the detectors that have written one or recorded a failure, parse errors
     * included, by whichever trigger ran them.
     *
     * @returns {BreakageEntry[]}
     */
    getBreakageReportData() {
      const results = [];
      for (const { detectorId } of this._eachDetector()) {
        const entry = __privateGet(this, _breakage).entry(detectorId, __privateGet(this, _states).get(detectorId)?.done ?? false);
        if (entry) results.push(entry);
      }
      return results;
    }
  };
  _detectors2 = new WeakMap();
  _states = new WeakMap();
  _compiled = new WeakMap();
  _breakage = new WeakMap();
  _autoDetectors = new WeakMap();
  _timers = new WeakMap();
  _detectorPerfEnabled = new WeakMap();
  _reader = new WeakMap();
  _parsedSettings = new WeakMap();

  // lib/sjcl.js
  var sjcl = (() => {
    "use strict";
    var sjcl2 = {
      /**
       * Symmetric ciphers.
       * @namespace
       */
      cipher: {},
      /**
       * Hash functions.  Right now only SHA256 is implemented.
       * @namespace
       */
      hash: {},
      /**
       * Key exchange functions.  Right now only SRP is implemented.
       * @namespace
       */
      keyexchange: {},
      /**
       * Cipher modes of operation.
       * @namespace
       */
      mode: {},
      /**
       * Miscellaneous.  HMAC and PBKDF2.
       * @namespace
       */
      misc: {},
      /**
       * Bit array encoders and decoders.
       * @namespace
       *
       * @description
       * The members of this namespace are functions which translate between
       * SJCL's bitArrays and other objects (usually strings).  Because it
       * isn't always clear which direction is encoding and which is decoding,
       * the method names are "fromBits" and "toBits".
       */
      codec: {},
      /**
       * Exceptions.
       * @namespace
       */
      exception: {
        /**
         * Ciphertext is corrupt.
         * @constructor
         */
        corrupt: function(message) {
          this.toString = function() {
            return "CORRUPT: " + this.message;
          };
          this.message = message;
        },
        /**
         * Invalid parameter.
         * @constructor
         */
        invalid: function(message) {
          this.toString = function() {
            return "INVALID: " + this.message;
          };
          this.message = message;
        },
        /**
         * Bug or missing feature in SJCL.
         * @constructor
         */
        bug: function(message) {
          this.toString = function() {
            return "BUG: " + this.message;
          };
          this.message = message;
        },
        /**
         * Something isn't ready.
         * @constructor
         */
        notReady: function(message) {
          this.toString = function() {
            return "NOT READY: " + this.message;
          };
          this.message = message;
        }
      }
    };
    sjcl2.bitArray = {
      /**
       * Array slices in units of bits.
       * @param {bitArray} a The array to slice.
       * @param {Number} bstart The offset to the start of the slice, in bits.
       * @param {Number} bend The offset to the end of the slice, in bits.  If this is undefined,
       * slice until the end of the array.
       * @return {bitArray} The requested slice.
       */
      bitSlice: function(a2, bstart, bend) {
        a2 = sjcl2.bitArray._shiftRight(a2.slice(bstart / 32), 32 - (bstart & 31)).slice(1);
        return bend === void 0 ? a2 : sjcl2.bitArray.clamp(a2, bend - bstart);
      },
      /**
       * Extract a number packed into a bit array.
       * @param {bitArray} a The array to slice.
       * @param {Number} bstart The offset to the start of the slice, in bits.
       * @param {Number} blength The length of the number to extract.
       * @return {Number} The requested slice.
       */
      extract: function(a2, bstart, blength) {
        var x2, sh = Math.floor(-bstart - blength & 31);
        if ((bstart + blength - 1 ^ bstart) & -32) {
          x2 = a2[bstart / 32 | 0] << 32 - sh ^ a2[bstart / 32 + 1 | 0] >>> sh;
        } else {
          x2 = a2[bstart / 32 | 0] >>> sh;
        }
        return x2 & (1 << blength) - 1;
      },
      /**
       * Concatenate two bit arrays.
       * @param {bitArray} a1 The first array.
       * @param {bitArray} a2 The second array.
       * @return {bitArray} The concatenation of a1 and a2.
       */
      concat: function(a1, a2) {
        if (a1.length === 0 || a2.length === 0) {
          return a1.concat(a2);
        }
        var last2 = a1[a1.length - 1], shift = sjcl2.bitArray.getPartial(last2);
        if (shift === 32) {
          return a1.concat(a2);
        } else {
          return sjcl2.bitArray._shiftRight(a2, shift, last2 | 0, a1.slice(0, a1.length - 1));
        }
      },
      /**
       * Find the length of an array of bits.
       * @param {bitArray} a The array.
       * @return {Number} The length of a, in bits.
       */
      bitLength: function(a2) {
        var l = a2.length, x2;
        if (l === 0) {
          return 0;
        }
        x2 = a2[l - 1];
        return (l - 1) * 32 + sjcl2.bitArray.getPartial(x2);
      },
      /**
       * Truncate an array.
       * @param {bitArray} a The array.
       * @param {Number} len The length to truncate to, in bits.
       * @return {bitArray} A new array, truncated to len bits.
       */
      clamp: function(a2, len) {
        if (a2.length * 32 < len) {
          return a2;
        }
        a2 = a2.slice(0, Math.ceil(len / 32));
        var l = a2.length;
        len = len & 31;
        if (l > 0 && len) {
          a2[l - 1] = sjcl2.bitArray.partial(len, a2[l - 1] & 2147483648 >> len - 1, 1);
        }
        return a2;
      },
      /**
       * Make a partial word for a bit array.
       * @param {Number} len The number of bits in the word.
       * @param {Number} x The bits.
       * @param {Number} [_end=0] Pass 1 if x has already been shifted to the high side.
       * @return {Number} The partial word.
       */
      partial: function(len, x2, _end) {
        if (len === 32) {
          return x2;
        }
        return (_end ? x2 | 0 : x2 << 32 - len) + len * 1099511627776;
      },
      /**
       * Get the number of bits used by a partial word.
       * @param {Number} x The partial word.
       * @return {Number} The number of bits used by the partial word.
       */
      getPartial: function(x2) {
        return Math.round(x2 / 1099511627776) || 32;
      },
      /**
       * Compare two arrays for equality in a predictable amount of time.
       * @param {bitArray} a The first array.
       * @param {bitArray} b The second array.
       * @return {boolean} true if a == b; false otherwise.
       */
      equal: function(a2, b2) {
        if (sjcl2.bitArray.bitLength(a2) !== sjcl2.bitArray.bitLength(b2)) {
          return false;
        }
        var x2 = 0, i;
        for (i = 0; i < a2.length; i++) {
          x2 |= a2[i] ^ b2[i];
        }
        return x2 === 0;
      },
      /** Shift an array right.
       * @param {bitArray} a The array to shift.
       * @param {Number} shift The number of bits to shift.
       * @param {Number} [carry=0] A byte to carry in
       * @param {bitArray} [out=[]] An array to prepend to the output.
       * @private
       */
      _shiftRight: function(a2, shift, carry, out) {
        var i, last2 = 0, shift2;
        if (out === void 0) {
          out = [];
        }
        for (; shift >= 32; shift -= 32) {
          out.push(carry);
          carry = 0;
        }
        if (shift === 0) {
          return out.concat(a2);
        }
        for (i = 0; i < a2.length; i++) {
          out.push(carry | a2[i] >>> shift);
          carry = a2[i] << 32 - shift;
        }
        last2 = a2.length ? a2[a2.length - 1] : 0;
        shift2 = sjcl2.bitArray.getPartial(last2);
        out.push(sjcl2.bitArray.partial(shift + shift2 & 31, shift + shift2 > 32 ? carry : out.pop(), 1));
        return out;
      },
      /** xor a block of 4 words together.
       * @private
       */
      _xor4: function(x2, y) {
        return [x2[0] ^ y[0], x2[1] ^ y[1], x2[2] ^ y[2], x2[3] ^ y[3]];
      },
      /** byteswap a word array inplace.
       * (does not handle partial words)
       * @param {sjcl.bitArray} a word array
       * @return {sjcl.bitArray} byteswapped array
       */
      byteswapM: function(a2) {
        var i, v2, m = 65280;
        for (i = 0; i < a2.length; ++i) {
          v2 = a2[i];
          a2[i] = v2 >>> 24 | v2 >>> 8 & m | (v2 & m) << 8 | v2 << 24;
        }
        return a2;
      }
    };
    sjcl2.codec.utf8String = {
      /** Convert from a bitArray to a UTF-8 string. */
      fromBits: function(arr) {
        var out = "", bl = sjcl2.bitArray.bitLength(arr), i, tmp;
        for (i = 0; i < bl / 8; i++) {
          if ((i & 3) === 0) {
            tmp = arr[i / 4];
          }
          out += String.fromCharCode(tmp >>> 8 >>> 8 >>> 8);
          tmp <<= 8;
        }
        return decodeURIComponent(escape(out));
      },
      /** Convert from a UTF-8 string to a bitArray. */
      toBits: function(str) {
        str = unescape(encodeURIComponent(str));
        var out = [], i, tmp = 0;
        for (i = 0; i < str.length; i++) {
          tmp = tmp << 8 | str.charCodeAt(i);
          if ((i & 3) === 3) {
            out.push(tmp);
            tmp = 0;
          }
        }
        if (i & 3) {
          out.push(sjcl2.bitArray.partial(8 * (i & 3), tmp));
        }
        return out;
      }
    };
    sjcl2.codec.hex = {
      /** Convert from a bitArray to a hex string. */
      fromBits: function(arr) {
        var out = "", i;
        for (i = 0; i < arr.length; i++) {
          out += ((arr[i] | 0) + 263882790666240).toString(16).substr(4);
        }
        return out.substr(0, sjcl2.bitArray.bitLength(arr) / 4);
      },
      /** Convert from a hex string to a bitArray. */
      toBits: function(str) {
        var i, out = [], len;
        str = str.replace(/\s|0x/g, "");
        len = str.length;
        str = str + "00000000";
        for (i = 0; i < str.length; i += 8) {
          out.push(parseInt(str.substr(i, 8), 16) ^ 0);
        }
        return sjcl2.bitArray.clamp(out, len * 4);
      }
    };
    sjcl2.hash.sha256 = function(hash) {
      if (!this._key[0]) {
        this._precompute();
      }
      if (hash) {
        this._h = hash._h.slice(0);
        this._buffer = hash._buffer.slice(0);
        this._length = hash._length;
      } else {
        this.reset();
      }
    };
    sjcl2.hash.sha256.hash = function(data) {
      return new sjcl2.hash.sha256().update(data).finalize();
    };
    sjcl2.hash.sha256.prototype = {
      /**
       * The hash's block size, in bits.
       * @constant
       */
      blockSize: 512,
      /**
       * Reset the hash state.
       * @return this
       */
      reset: function() {
        this._h = this._init.slice(0);
        this._buffer = [];
        this._length = 0;
        return this;
      },
      /**
       * Input several words to the hash.
       * @param {bitArray|String} data the data to hash.
       * @return this
       */
      update: function(data) {
        if (typeof data === "string") {
          data = sjcl2.codec.utf8String.toBits(data);
        }
        var i, b2 = this._buffer = sjcl2.bitArray.concat(this._buffer, data), ol = this._length, nl = this._length = ol + sjcl2.bitArray.bitLength(data);
        if (nl > 9007199254740991) {
          throw new sjcl2.exception.invalid("Cannot hash more than 2^53 - 1 bits");
        }
        if (typeof Uint32Array !== "undefined") {
          var c = new Uint32Array(b2);
          var j2 = 0;
          for (i = 512 + ol - (512 + ol & 511); i <= nl; i += 512) {
            this._block(c.subarray(16 * j2, 16 * (j2 + 1)));
            j2 += 1;
          }
          b2.splice(0, 16 * j2);
        } else {
          for (i = 512 + ol - (512 + ol & 511); i <= nl; i += 512) {
            this._block(b2.splice(0, 16));
          }
        }
        return this;
      },
      /**
       * Complete hashing and output the hash value.
       * @return {bitArray} The hash value, an array of 8 big-endian words.
       */
      finalize: function() {
        var i, b2 = this._buffer, h = this._h;
        b2 = sjcl2.bitArray.concat(b2, [sjcl2.bitArray.partial(1, 1)]);
        for (i = b2.length + 2; i & 15; i++) {
          b2.push(0);
        }
        b2.push(Math.floor(this._length / 4294967296));
        b2.push(this._length | 0);
        while (b2.length) {
          this._block(b2.splice(0, 16));
        }
        this.reset();
        return h;
      },
      /**
       * The SHA-256 initialization vector, to be precomputed.
       * @private
       */
      _init: [],
      /*
      _init:[0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19],
      */
      /**
       * The SHA-256 hash key, to be precomputed.
       * @private
       */
      _key: [],
      /*
      _key:
        [0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
         0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
         0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
         0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
         0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
         0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
         0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
         0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2],
      */
      /**
       * Function to precompute _init and _key.
       * @private
       */
      _precompute: function() {
        var i = 0, prime = 2, factor, isPrime;
        function frac(x2) {
          return (x2 - Math.floor(x2)) * 4294967296 | 0;
        }
        for (; i < 64; prime++) {
          isPrime = true;
          for (factor = 2; factor * factor <= prime; factor++) {
            if (prime % factor === 0) {
              isPrime = false;
              break;
            }
          }
          if (isPrime) {
            if (i < 8) {
              this._init[i] = frac(Math.pow(prime, 1 / 2));
            }
            this._key[i] = frac(Math.pow(prime, 1 / 3));
            i++;
          }
        }
      },
      /**
       * Perform one cycle of SHA-256.
       * @param {Uint32Array|bitArray} w one block of words.
       * @private
       */
      _block: function(w2) {
        var i, tmp, a2, b2, h = this._h, k = this._key, h0 = h[0], h1 = h[1], h2 = h[2], h3 = h[3], h4 = h[4], h5 = h[5], h6 = h[6], h7 = h[7];
        for (i = 0; i < 64; i++) {
          if (i < 16) {
            tmp = w2[i];
          } else {
            a2 = w2[i + 1 & 15];
            b2 = w2[i + 14 & 15];
            tmp = w2[i & 15] = (a2 >>> 7 ^ a2 >>> 18 ^ a2 >>> 3 ^ a2 << 25 ^ a2 << 14) + (b2 >>> 17 ^ b2 >>> 19 ^ b2 >>> 10 ^ b2 << 15 ^ b2 << 13) + w2[i & 15] + w2[i + 9 & 15] | 0;
          }
          tmp = tmp + h7 + (h4 >>> 6 ^ h4 >>> 11 ^ h4 >>> 25 ^ h4 << 26 ^ h4 << 21 ^ h4 << 7) + (h6 ^ h4 & (h5 ^ h6)) + k[i];
          h7 = h6;
          h6 = h5;
          h5 = h4;
          h4 = h3 + tmp | 0;
          h3 = h2;
          h2 = h1;
          h1 = h0;
          h0 = tmp + (h1 & h2 ^ h3 & (h1 ^ h2)) + (h1 >>> 2 ^ h1 >>> 13 ^ h1 >>> 22 ^ h1 << 30 ^ h1 << 19 ^ h1 << 10) | 0;
        }
        h[0] = h[0] + h0 | 0;
        h[1] = h[1] + h1 | 0;
        h[2] = h[2] + h2 | 0;
        h[3] = h[3] + h3 | 0;
        h[4] = h[4] + h4 | 0;
        h[5] = h[5] + h5 | 0;
        h[6] = h[6] + h6 | 0;
        h[7] = h[7] + h7 | 0;
      }
    };
    sjcl2.misc.hmac = function(key, Hash) {
      this._hash = Hash = Hash || sjcl2.hash.sha256;
      var exKey = [[], []], i, bs = Hash.prototype.blockSize / 32;
      this._baseHash = [new Hash(), new Hash()];
      if (key.length > bs) {
        key = Hash.hash(key);
      }
      for (i = 0; i < bs; i++) {
        exKey[0][i] = key[i] ^ 909522486;
        exKey[1][i] = key[i] ^ 1549556828;
      }
      this._baseHash[0].update(exKey[0]);
      this._baseHash[1].update(exKey[1]);
      this._resultHash = new Hash(this._baseHash[0]);
    };
    sjcl2.misc.hmac.prototype.encrypt = sjcl2.misc.hmac.prototype.mac = function(data) {
      if (!this._updated) {
        this.update(data);
        return this.digest(data);
      } else {
        throw new sjcl2.exception.invalid("encrypt on already updated hmac called!");
      }
    };
    sjcl2.misc.hmac.prototype.reset = function() {
      this._resultHash = new this._hash(this._baseHash[0]);
      this._updated = false;
    };
    sjcl2.misc.hmac.prototype.update = function(data) {
      this._updated = true;
      this._resultHash.update(data);
    };
    sjcl2.misc.hmac.prototype.digest = function() {
      var w2 = this._resultHash.finalize(), result = new this._hash(this._baseHash[1]).update(w2).finalize();
      this.reset();
      return result;
    };
    return sjcl2;
  })();

  // src/crypto.js
  function getDataKeySync(sessionKey, domainKey, inputData) {
    const hmac = new /** @type {any} */
    sjcl.misc.hmac(
      /** @type {any} */
      sjcl.codec.utf8String.toBits(sessionKey + domainKey),
      /** @type {any} */
      sjcl.hash.sha256
    );
    return (
      /** @type {string} */
      /** @type {any} */
      sjcl.codec.hex.fromBits(hmac.encrypt(inputData))
    );
  }

  // src/features/fingerprinting-audio.js
  var FingerprintingAudio = class extends ContentFeature {
    init(args) {
      const { sessionKey, site } = args;
      const domainKey = site.domain;
      function transformArrayData(channelData, domainKey2, sessionKey2, thisArg) {
        let { audioKey } = getCachedResponse(thisArg, args);
        if (!audioKey) {
          let cdSum = 0;
          for (const k in channelData) {
            cdSum += channelData[k];
          }
          if (cdSum === 0) {
            return;
          }
          audioKey = getDataKeySync(sessionKey2, domainKey2, cdSum);
          setCache(thisArg, args, audioKey);
        }
        iterateDataKey(audioKey, (item, byte) => {
          const itemAudioIndex = item % channelData.length;
          let factor = byte * 1e-7;
          if (byte ^ 1) {
            factor = 0 - factor;
          }
          channelData[itemAudioIndex] = channelData[itemAudioIndex] + factor;
        });
      }
      const copyFromChannelProxy = new DDGProxy(this, AudioBuffer.prototype, "copyFromChannel", {
        apply(target, thisArg, args2) {
          const [source, channelNumber, startInChannel] = args2;
          if (
            // If channelNumber is longer than arrayBuffer number of channels then call the default method to throw
            // @ts-expect-error - error TS18048: 'thisArg' is possibly 'undefined'
            channelNumber > thisArg.numberOfChannels || // If startInChannel is longer than the arrayBuffer length then call the default method to throw
            // @ts-expect-error - error TS18048: 'thisArg' is possibly 'undefined'
            startInChannel > thisArg.length
          ) {
            return DDGReflect.apply(target, thisArg, args2);
          }
          try {
            thisArg.getChannelData(channelNumber).slice(startInChannel).forEach((val, index) => {
              source[index] = val;
            });
          } catch {
            return DDGReflect.apply(target, thisArg, args2);
          }
        }
      });
      copyFromChannelProxy.overload();
      const cacheExpiry = 60;
      const cacheData = /* @__PURE__ */ new WeakMap();
      function getCachedResponse(thisArg, args2) {
        const data = cacheData.get(thisArg);
        const timeNow = Date.now();
        if (data && data.args === JSON.stringify(args2) && data.expires > timeNow) {
          data.expires = timeNow + cacheExpiry;
          cacheData.set(thisArg, data);
          return data;
        }
        return { audioKey: null };
      }
      function setCache(thisArg, args2, audioKey) {
        cacheData.set(thisArg, { args: JSON.stringify(args2), expires: Date.now() + cacheExpiry, audioKey });
      }
      const getChannelDataProxy = new DDGProxy(this, AudioBuffer.prototype, "getChannelData", {
        apply(target, thisArg, args2) {
          const channelData = DDGReflect.apply(target, thisArg, args2);
          try {
            transformArrayData(channelData, domainKey, sessionKey, thisArg, args2);
          } catch {
          }
          return channelData;
        }
      });
      getChannelDataProxy.overload();
      const audioMethods = ["getByteTimeDomainData", "getFloatTimeDomainData", "getByteFrequencyData", "getFloatFrequencyData"];
      for (const methodName of audioMethods) {
        const proxy = new DDGProxy(this, AnalyserNode.prototype, methodName, {
          apply(target, thisArg, args2) {
            DDGReflect.apply(target, thisArg, args2);
            try {
              transformArrayData(args2[0], domainKey, sessionKey, thisArg, args2);
            } catch {
            }
          }
        });
        proxy.overload();
      }
    }
  };

  // src/features/fingerprinting-battery.js
  var FingerprintingBattery = class extends ContentFeature {
    init() {
      if (globalThis.navigator.getBattery) {
        const BatteryManager = globalThis.BatteryManager;
        const spoofedValues = {
          charging: true,
          chargingTime: 0,
          dischargingTime: Infinity,
          level: 1
        };
        const eventProperties = ["onchargingchange", "onchargingtimechange", "ondischargingtimechange", "onlevelchange"];
        for (const [prop, val] of Object.entries(spoofedValues)) {
          try {
            this.defineProperty(BatteryManager.prototype, prop, {
              enumerable: true,
              configurable: true,
              get: () => {
                return val;
              }
            });
          } catch (e) {
          }
        }
        for (const eventProp of eventProperties) {
          try {
            this.defineProperty(BatteryManager.prototype, eventProp, {
              enumerable: true,
              configurable: true,
              set: (x2) => x2,
              // noop
              get: () => {
                return null;
              }
            });
          } catch (e) {
          }
        }
      }
    }
  };

  // src/canvas.js
  var import_seedrandom = __toESM(require_seedrandom2(), 1);
  function computeOffScreenCanvas(canvas, domainKey, sessionKey, getImageDataProxy, ctx) {
    if (!ctx) {
      ctx = canvas.getContext("2d");
    }
    const offScreenCanvas = document.createElement("canvas");
    offScreenCanvas.width = canvas.width;
    offScreenCanvas.height = canvas.height;
    const offScreenCtx = offScreenCanvas.getContext("2d");
    let rasterizedCtx = ctx;
    const rasterizeToCanvas = !(ctx instanceof CanvasRenderingContext2D);
    if (rasterizeToCanvas) {
      rasterizedCtx = offScreenCtx;
      offScreenCtx.drawImage(canvas, 0, 0);
    }
    let imageData = getImageDataProxy._native.apply(rasterizedCtx, [0, 0, canvas.width, canvas.height]);
    imageData = modifyPixelData(imageData, sessionKey, domainKey, canvas.width);
    if (rasterizeToCanvas) {
      clearCanvas(offScreenCtx);
    }
    offScreenCtx.putImageData(imageData, 0, 0);
    return { offScreenCanvas, offScreenCtx };
  }
  function clearCanvas(canvasContext) {
    canvasContext.save();
    canvasContext.globalCompositeOperation = "destination-out";
    canvasContext.fillStyle = "rgb(255,255,255)";
    canvasContext.fillRect(0, 0, canvasContext.canvas.width, canvasContext.canvas.height);
    canvasContext.restore();
  }
  function modifyPixelData(imageData, domainKey, sessionKey, width) {
    const d = imageData.data;
    const length = d.length / 4;
    let checkSum = 0;
    const mappingArray = [];
    for (let i = 0; i < length; i += 4) {
      if (!shouldIgnorePixel(d, i) && !adjacentSame(d, i, width)) {
        mappingArray.push(i);
        checkSum += /** @type {number} */
        d[i] + /** @type {number} */
        d[i + 1] + /** @type {number} */
        d[i + 2] + /** @type {number} */
        d[i + 3];
      }
    }
    const windowHash = getDataKeySync(sessionKey, domainKey, checkSum);
    const rng = new import_seedrandom.default(windowHash);
    for (let i = 0; i < mappingArray.length; i++) {
      const rand = rng();
      const byte = Math.floor(rand * 10);
      const channel = byte % 3;
      const pixelCanvasIndex = (
        /** @type {number} */
        mappingArray[i] + channel
      );
      d[pixelCanvasIndex] = /** @type {number} */
      d[pixelCanvasIndex] ^ byte & 1;
    }
    return imageData;
  }
  function adjacentSame(imageData, index, width) {
    const widthPixel = width * 4;
    const x2 = index % widthPixel;
    const maxLength = imageData.length;
    if (x2 < widthPixel) {
      const right = index + 4;
      if (!pixelsSame(imageData, index, right)) {
        return false;
      }
      const diagonalRightUp = right - widthPixel;
      if (diagonalRightUp > 0 && !pixelsSame(imageData, index, diagonalRightUp)) {
        return false;
      }
      const diagonalRightDown = right + widthPixel;
      if (diagonalRightDown < maxLength && !pixelsSame(imageData, index, diagonalRightDown)) {
        return false;
      }
    }
    if (x2 > 0) {
      const left = index - 4;
      if (!pixelsSame(imageData, index, left)) {
        return false;
      }
      const diagonalLeftUp = left - widthPixel;
      if (diagonalLeftUp > 0 && !pixelsSame(imageData, index, diagonalLeftUp)) {
        return false;
      }
      const diagonalLeftDown = left + widthPixel;
      if (diagonalLeftDown < maxLength && !pixelsSame(imageData, index, diagonalLeftDown)) {
        return false;
      }
    }
    const up = index - widthPixel;
    if (up > 0 && !pixelsSame(imageData, index, up)) {
      return false;
    }
    const down = index + widthPixel;
    if (down < maxLength && !pixelsSame(imageData, index, down)) {
      return false;
    }
    return true;
  }
  function pixelsSame(imageData, index, index2) {
    return imageData[index] === imageData[index2] && imageData[index + 1] === imageData[index2 + 1] && imageData[index + 2] === imageData[index2 + 2] && imageData[index + 3] === imageData[index2 + 3];
  }
  function shouldIgnorePixel(imageData, index) {
    if (imageData[index + 3] === 0) {
      return true;
    }
    return false;
  }

  // src/features/fingerprinting-canvas.js
  var FingerprintingCanvas = class extends ContentFeature {
    init(args) {
      const { sessionKey, site } = args;
      const domainKey = site.domain;
      const additionalEnabledCheck = this.getFeatureSettingEnabled("additionalEnabledCheck");
      if (!additionalEnabledCheck) {
        return;
      }
      const supportsWebGl = this.getFeatureSettingEnabled("webGl");
      const unsafeCanvases = /* @__PURE__ */ new WeakSet();
      const canvasContexts = /* @__PURE__ */ new WeakMap();
      const canvasCache = /* @__PURE__ */ new WeakMap();
      function clearCache(canvas) {
        canvasCache.delete(canvas);
      }
      function treatAsUnsafe(canvas) {
        unsafeCanvases.add(canvas);
        clearCache(canvas);
      }
      const proxy = new DDGProxy(this, HTMLCanvasElement.prototype, "getContext", {
        apply(target, thisArg, args2) {
          const context = DDGReflect.apply(target, thisArg, args2);
          try {
            canvasContexts.set(thisArg, context);
          } catch {
          }
          return context;
        }
      });
      proxy.overload();
      const safeMethods = this.getFeatureSetting("safeMethods") ?? ["putImageData", "drawImage"];
      for (const methodName of safeMethods) {
        const safeMethodProxy = new DDGProxy(this, CanvasRenderingContext2D.prototype, methodName, {
          apply(target, thisArg, args2) {
            if (methodName === "drawImage" && args2[0] && args2[0] instanceof HTMLCanvasElement) {
              treatAsUnsafe(args2[0]);
            } else {
              clearCache(thisArg.canvas);
            }
            return DDGReflect.apply(target, thisArg, args2);
          }
        });
        safeMethodProxy.overload();
      }
      const unsafeMethods = this.getFeatureSetting("unsafeMethods") ?? [
        "strokeRect",
        "bezierCurveTo",
        "quadraticCurveTo",
        "arcTo",
        "ellipse",
        "rect",
        "fill",
        "stroke",
        "lineTo",
        "beginPath",
        "closePath",
        "arc",
        "fillText",
        "fillRect",
        "strokeText",
        "createConicGradient",
        "createLinearGradient",
        "createRadialGradient",
        "createPattern"
      ];
      for (const methodName of unsafeMethods) {
        if (methodName in CanvasRenderingContext2D.prototype) {
          const unsafeProxy = new DDGProxy(this, CanvasRenderingContext2D.prototype, methodName, {
            apply(target, thisArg, args2) {
              treatAsUnsafe(thisArg.canvas);
              return DDGReflect.apply(target, thisArg, args2);
            }
          });
          unsafeProxy.overload();
        }
      }
      if (supportsWebGl) {
        const unsafeGlMethods = this.getFeatureSetting("unsafeGlMethods") ?? [
          "commit",
          "compileShader",
          "shaderSource",
          "attachShader",
          "createProgram",
          "linkProgram",
          "drawElements",
          "drawArrays"
        ];
        const glContexts = [WebGLRenderingContext];
        if ("WebGL2RenderingContext" in globalThis) {
          glContexts.push(WebGL2RenderingContext);
        }
        for (const context of glContexts) {
          for (const methodName of unsafeGlMethods) {
            if (methodName in context.prototype) {
              const unsafeProxy = new DDGProxy(this, context.prototype, methodName, {
                apply(target, thisArg, args2) {
                  treatAsUnsafe(thisArg.canvas);
                  return DDGReflect.apply(target, thisArg, args2);
                }
              });
              unsafeProxy.overload();
            }
          }
        }
      }
      const getImageDataProxy = new DDGProxy(this, CanvasRenderingContext2D.prototype, "getImageData", {
        apply(target, thisArg, args2) {
          if (!unsafeCanvases.has(thisArg.canvas)) {
            return DDGReflect.apply(target, thisArg, args2);
          }
          try {
            const { offScreenCtx } = getCachedOffScreenCanvasOrCompute(thisArg.canvas, domainKey, sessionKey);
            return DDGReflect.apply(target, offScreenCtx, args2);
          } catch {
          }
          return DDGReflect.apply(target, thisArg, args2);
        }
      });
      getImageDataProxy.overload();
      function getCachedOffScreenCanvasOrCompute(canvas, domainKey2, sessionKey2) {
        let result;
        if (canvasCache.has(canvas)) {
          result = canvasCache.get(canvas);
        } else {
          const ctx = canvasContexts.get(canvas);
          result = computeOffScreenCanvas(canvas, domainKey2, sessionKey2, getImageDataProxy, ctx);
          canvasCache.set(canvas, result);
        }
        return result;
      }
      const canvasMethods = this.getFeatureSetting("canvasMethods") ?? ["toDataURL", "toBlob"];
      for (const methodName of canvasMethods) {
        const proxy2 = new DDGProxy(this, HTMLCanvasElement.prototype, methodName, {
          apply(target, thisArg, args2) {
            if (!unsafeCanvases.has(thisArg)) {
              return DDGReflect.apply(target, thisArg, args2);
            }
            try {
              const { offScreenCanvas } = getCachedOffScreenCanvasOrCompute(thisArg, domainKey, sessionKey);
              return DDGReflect.apply(target, offScreenCanvas, args2);
            } catch {
              return DDGReflect.apply(target, thisArg, args2);
            }
          }
        });
        proxy2.overload();
      }
    }
  };

  // src/features/google-rejected.js
  var GoogleRejected = class extends ContentFeature {
    init() {
      try {
        if ("browsingTopics" in Document.prototype) {
          delete Document.prototype.browsingTopics;
        }
        if ("joinAdInterestGroup" in Navigator.prototype) {
          delete Navigator.prototype.joinAdInterestGroup;
        }
        if ("leaveAdInterestGroup" in Navigator.prototype) {
          delete Navigator.prototype.leaveAdInterestGroup;
        }
        if ("updateAdInterestGroups" in Navigator.prototype) {
          delete Navigator.prototype.updateAdInterestGroups;
        }
        if ("runAdAuction" in Navigator.prototype) {
          delete Navigator.prototype.runAdAuction;
        }
        if ("adAuctionComponents" in Navigator.prototype) {
          delete Navigator.prototype.adAuctionComponents;
        }
      } catch {
      }
    }
  };

  // src/features/gpc.js
  var GlobalPrivacyControl = class extends ContentFeature {
    /**
     * @param {{globalPrivacyControlValue?: boolean}} args
     */
    init(args) {
      try {
        if (args.globalPrivacyControlValue) {
          if (navigator.globalPrivacyControl) return;
          this.defineProperty(Navigator.prototype, "globalPrivacyControl", {
            get: () => true,
            configurable: true,
            enumerable: true
          });
        } else {
          if (typeof navigator.globalPrivacyControl !== "undefined") return;
          this.defineProperty(Navigator.prototype, "globalPrivacyControl", {
            get: () => false,
            configurable: true,
            enumerable: true
          });
        }
      } catch {
      }
    }
  };

  // src/features/fingerprinting-hardware.js
  var FingerprintingHardware = class extends ContentFeature {
    init() {
      this.wrapProperty(globalThis.Navigator.prototype, "keyboard", {
        get: () => {
          return this.getFeatureAttr("keyboard");
        }
      });
      this.wrapProperty(globalThis.Navigator.prototype, "hardwareConcurrency", {
        get: () => {
          return this.getFeatureAttr("hardwareConcurrency", 2);
        }
      });
      this.wrapProperty(globalThis.Navigator.prototype, "deviceMemory", {
        get: () => {
          return this.getFeatureAttr("deviceMemory", 8);
        }
      });
    }
  };

  // src/features/referrer.js
  var Referrer = class extends ContentFeature {
    init() {
      if (document.referrer && new URL(document.URL).hostname !== new URL(document.referrer).hostname) {
        const trimmedReferer = new URL(document.referrer).origin + "/";
        this.wrapProperty(Document.prototype, "referrer", {
          get: () => trimmedReferer
        });
      }
    }
  };

  // src/features/fingerprinting-screen-size.js
  var FingerprintingScreenSize = class extends ContentFeature {
    constructor() {
      super(...arguments);
      __publicField(this, "origPropertyValues", {});
    }
    init() {
      this.origPropertyValues.availTop = globalThis.screen.availTop;
      this.wrapProperty(globalThis.Screen.prototype, "availTop", {
        get: () => this.getFeatureAttr("availTop", 0)
      });
      this.origPropertyValues.availLeft = globalThis.screen.availLeft;
      this.wrapProperty(globalThis.Screen.prototype, "availLeft", {
        get: () => this.getFeatureAttr("availLeft", 0)
      });
      this.origPropertyValues.availWidth = globalThis.screen.availWidth;
      const forcedAvailWidthValue = globalThis.screen.width;
      this.wrapProperty(globalThis.Screen.prototype, "availWidth", {
        get: () => forcedAvailWidthValue
      });
      this.origPropertyValues.availHeight = globalThis.screen.availHeight;
      const forcedAvailHeightValue = globalThis.screen.height;
      this.wrapProperty(globalThis.Screen.prototype, "availHeight", {
        get: () => forcedAvailHeightValue
      });
      this.origPropertyValues.colorDepth = globalThis.screen.colorDepth;
      this.wrapProperty(globalThis.Screen.prototype, "colorDepth", {
        get: () => this.getFeatureAttr("colorDepth", 24)
      });
      this.origPropertyValues.pixelDepth = globalThis.screen.pixelDepth;
      this.wrapProperty(globalThis.Screen.prototype, "pixelDepth", {
        get: () => this.getFeatureAttr("pixelDepth", 24)
      });
      globalThis.window.addEventListener("resize", () => {
        this.setWindowDimensions();
      });
      this.setWindowDimensions();
    }
    /**
     * normalize window dimensions, if more than one monitor is in play.
     *  X/Y values are set in the browser based on distance to the main monitor top or left, which
     * can mean second or more monitors have very large or negative values. This function maps a given
     * given coordinate value to the proper place on the main screen.
     */
    normalizeWindowDimension(value, targetDimension) {
      if (value > targetDimension) {
        return value % targetDimension;
      }
      if (value < 0) {
        return targetDimension + value;
      }
      return value;
    }
    setWindowPropertyValue(property, value) {
      try {
        this.defineProperty(globalThis, property, {
          get: () => value,
          set: () => {
          },
          configurable: true,
          enumerable: true
        });
      } catch (e) {
      }
    }
    /**
     * Fix window dimensions. The extension runs in a different JS context than the
     * page, so we can inject the correct screen values as the window is resized,
     * ensuring that no information is leaked as the dimensions change, but also that the
     * values change correctly for valid use cases.
     */
    setWindowDimensions() {
      try {
        const window2 = globalThis;
        const top = globalThis.top;
        const normalizedY = this.normalizeWindowDimension(window2.screenY, window2.screen.height);
        const normalizedX = this.normalizeWindowDimension(window2.screenX, window2.screen.width);
        if (normalizedY <= this.origPropertyValues.availTop) {
          this.setWindowPropertyValue("screenY", 0);
          this.setWindowPropertyValue("screenTop", 0);
        } else {
          this.setWindowPropertyValue("screenY", normalizedY);
          this.setWindowPropertyValue("screenTop", normalizedY);
        }
        if (top.window.outerHeight >= this.origPropertyValues.availHeight - 1) {
          this.setWindowPropertyValue("outerHeight", top.window.screen.height);
        } else {
          try {
            this.setWindowPropertyValue("outerHeight", top.window.outerHeight);
          } catch (e) {
          }
        }
        if (normalizedX <= this.origPropertyValues.availLeft) {
          this.setWindowPropertyValue("screenX", 0);
          this.setWindowPropertyValue("screenLeft", 0);
        } else {
          this.setWindowPropertyValue("screenX", normalizedX);
          this.setWindowPropertyValue("screenLeft", normalizedX);
        }
        if (top.window.outerWidth >= this.origPropertyValues.availWidth - 1) {
          this.setWindowPropertyValue("outerWidth", top.window.screen.width);
        } else {
          try {
            this.setWindowPropertyValue("outerWidth", top.window.outerWidth);
          } catch (e) {
          }
        }
      } catch (e) {
      }
    }
  };

  // src/features/fingerprinting-temporary-storage.js
  var FingerprintingTemporaryStorage = class extends ContentFeature {
    init() {
      const navigator2 = globalThis.navigator;
      const Navigator2 = globalThis.Navigator;
      if (navigator2.webkitTemporaryStorage) {
        try {
          const org = navigator2.webkitTemporaryStorage.queryUsageAndQuota;
          const tStorage = navigator2.webkitTemporaryStorage;
          tStorage.queryUsageAndQuota = function queryUsageAndQuota(callback, err) {
            const modifiedCallback = function(usedBytes, grantedBytes) {
              const maxBytesGranted = 4 * 1024 * 1024 * 1024;
              const spoofedGrantedBytes = Math.min(grantedBytes, maxBytesGranted);
              callback(usedBytes, spoofedGrantedBytes);
            };
            org.call(navigator2.webkitTemporaryStorage, modifiedCallback, err);
          };
          this.defineProperty(Navigator2.prototype, "webkitTemporaryStorage", {
            get: () => tStorage,
            enumerable: true,
            configurable: true
          });
        } catch (e) {
        }
      }
    }
  };

  // src/type-utils.js
  function isObject(input) {
    return toString.call(input) === "[object Object]";
  }
  function isString(input) {
    return typeof input === "string";
  }

  // src/features/message-bridge/schema.js
  var _InstallProxy = class _InstallProxy {
    get name() {
      return _InstallProxy.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.featureName
     * @param {string} params.id
     */
    constructor(params) {
      this.featureName = params.featureName;
      this.id = params.id;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.featureName)) return null;
      if (!isString(params.id)) return null;
      return new _InstallProxy({ featureName: params.featureName, id: params.id });
    }
  };
  __publicField(_InstallProxy, "NAME", "INSTALL_BRIDGE");
  var InstallProxy = _InstallProxy;
  var _DidInstall = class _DidInstall {
    get name() {
      return _DidInstall.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.id
     */
    constructor(params) {
      this.id = params.id;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.id)) return null;
      return new _DidInstall({ id: params.id });
    }
  };
  __publicField(_DidInstall, "NAME", "DID_INSTALL");
  var DidInstall = _DidInstall;
  var _ProxyRequest = class _ProxyRequest {
    get name() {
      return _ProxyRequest.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.featureName
     * @param {string} params.method
     * @param {string} params.id
     * @param {Record<string, any>} [params.params]
     */
    constructor(params) {
      this.featureName = params.featureName;
      this.method = params.method;
      this.params = params.params;
      this.id = params.id;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.featureName)) return null;
      if (!isString(params.method)) return null;
      if (!isString(params.id)) return null;
      if (params.params && !isObject(params.params)) return null;
      return new _ProxyRequest({
        featureName: params.featureName,
        method: params.method,
        params: params.params,
        id: params.id
      });
    }
  };
  __publicField(_ProxyRequest, "NAME", "PROXY_REQUEST");
  var ProxyRequest = _ProxyRequest;
  var _ProxyResponse = class _ProxyResponse {
    get name() {
      return _ProxyResponse.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.featureName
     * @param {string} params.method
     * @param {string} params.id
     * @param {Record<string, any>} [params.result]
     * @param {import("@duckduckgo/messaging").MessageError} [params.error]
     */
    constructor(params) {
      this.featureName = params.featureName;
      this.method = params.method;
      this.result = params.result;
      this.error = params.error;
      this.id = params.id;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.featureName)) return null;
      if (!isString(params.method)) return null;
      if (!isString(params.id)) return null;
      if (params.result && !isObject(params.result)) return null;
      if (params.error && !isObject(params.error)) return null;
      return new _ProxyResponse({
        featureName: params.featureName,
        method: params.method,
        result: params.result,
        error: params.error,
        id: params.id
      });
    }
  };
  __publicField(_ProxyResponse, "NAME", "PROXY_RESPONSE");
  var ProxyResponse = _ProxyResponse;
  var _ProxyNotification = class _ProxyNotification {
    get name() {
      return _ProxyNotification.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.featureName
     * @param {string} params.method
     * @param {Record<string, any>} [params.params]
     */
    constructor(params) {
      this.featureName = params.featureName;
      this.method = params.method;
      this.params = params.params;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.featureName)) return null;
      if (!isString(params.method)) return null;
      if (params.params && !isObject(params.params)) return null;
      return new _ProxyNotification({
        featureName: params.featureName,
        method: params.method,
        params: params.params
      });
    }
  };
  __publicField(_ProxyNotification, "NAME", "PROXY_NOTIFICATION");
  var ProxyNotification = _ProxyNotification;
  var _SubscriptionRequest = class _SubscriptionRequest {
    get name() {
      return _SubscriptionRequest.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.featureName
     * @param {string} params.subscriptionName
     * @param {string} params.id
     */
    constructor(params) {
      this.featureName = params.featureName;
      this.subscriptionName = params.subscriptionName;
      this.id = params.id;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.featureName)) return null;
      if (!isString(params.subscriptionName)) return null;
      if (!isString(params.id)) return null;
      return new _SubscriptionRequest({
        featureName: params.featureName,
        subscriptionName: params.subscriptionName,
        id: params.id
      });
    }
  };
  __publicField(_SubscriptionRequest, "NAME", "SUBSCRIPTION_REQUEST");
  var SubscriptionRequest = _SubscriptionRequest;
  var _SubscriptionResponse = class _SubscriptionResponse {
    get name() {
      return _SubscriptionResponse.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.featureName
     * @param {string} params.subscriptionName
     * @param {string} params.id
     * @param {Record<string, any>} [params.params]
     */
    constructor(params) {
      this.featureName = params.featureName;
      this.subscriptionName = params.subscriptionName;
      this.id = params.id;
      this.params = params.params;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.featureName)) return null;
      if (!isString(params.subscriptionName)) return null;
      if (!isString(params.id)) return null;
      if (params.params && !isObject(params.params)) return null;
      return new _SubscriptionResponse({
        featureName: params.featureName,
        subscriptionName: params.subscriptionName,
        params: params.params,
        id: params.id
      });
    }
  };
  __publicField(_SubscriptionResponse, "NAME", "SUBSCRIPTION_RESPONSE");
  var SubscriptionResponse = _SubscriptionResponse;
  var _SubscriptionUnsubscribe = class _SubscriptionUnsubscribe {
    get name() {
      return _SubscriptionUnsubscribe.NAME;
    }
    /**
     * @param {object} params
     * @param {string} params.id
     */
    constructor(params) {
      this.id = params.id;
    }
    /**
     * @param {unknown} params
     */
    static create(params) {
      if (!isObject(params)) return null;
      if (!isString(params.id)) return null;
      return new _SubscriptionUnsubscribe({
        id: params.id
      });
    }
  };
  __publicField(_SubscriptionUnsubscribe, "NAME", "SUBSCRIPTION_UNSUBSCRIBE");
  var SubscriptionUnsubscribe = _SubscriptionUnsubscribe;

  // src/features/message-bridge/create-page-world-bridge.js
  var captured = {
    dispatchEvent,
    addEventListener,
    removeEventListener,
    CustomEvent: CustomEvent2,
    String: String2,
    Error: Error2,
    randomUUID
  };
  var ERROR_MSG = "Did not install Message Bridge";
  function createPageWorldBridge(featureName, token, context) {
    if (typeof featureName !== "string" || !token) {
      throw new captured.Error(ERROR_MSG);
    }
    if (isBeingFramed() || !isSecureContext) {
      throw new captured.Error(ERROR_MSG);
    }
    const appendToken = (eventName) => {
      return `${eventName}-${token}`;
    };
    const send = (incoming) => {
      if (!token) return;
      const event = new captured.CustomEvent(appendToken(incoming.name), { detail: incoming });
      captured.dispatchEvent(event);
    };
    let installed = false;
    const id = random();
    const evt = new InstallProxy({ featureName, id });
    const evtName = appendToken(DidInstall.NAME + "-" + id);
    const didInstall = (e) => {
      const result = DidInstall.create(e.detail);
      if (result && result.id === id) {
        installed = true;
      }
      captured.removeEventListener(evtName, didInstall);
    };
    captured.addEventListener(evtName, didInstall);
    send(evt);
    if (!installed) {
      throw new captured.Error(ERROR_MSG);
    }
    return createMessagingInterface(featureName, send, appendToken, context);
  }
  function random() {
    if (typeof captured.randomUUID !== "function") throw new Error("unreachable");
    return captured.randomUUID();
  }
  function createMessagingInterface(featureName, send, appendToken, context) {
    return {
      /**
       * @param {string} method
       * @param {Record<string, any>} params
       */
      notify(method, params) {
        context?.log.info("sending notify", method, params);
        send(
          new ProxyNotification({
            method,
            params,
            featureName
          })
        );
      },
      /**
       * @param {string} method
       * @param {Record<string, any>} params
       * @returns {Promise<any>}
       */
      request(method, params) {
        context?.log.info("sending request", method, params);
        const id = random();
        send(
          new ProxyRequest({
            method,
            params,
            featureName,
            id
          })
        );
        return new Promise((resolve, reject) => {
          const responseName = appendToken(ProxyResponse.NAME + "-" + id);
          const handler = (e) => {
            context?.log.info("received response", e.detail);
            const response = ProxyResponse.create(e.detail);
            if (response && response.id === id) {
              if ("error" in response && response.error) {
                reject(new Error(response.error.message));
              } else if ("result" in response) {
                resolve(response.result);
              }
              captured.removeEventListener(responseName, handler);
            }
          };
          captured.addEventListener(responseName, handler);
        });
      },
      /**
       * @param {string} name
       * @param {(d: unknown) => void} callback
       * @returns {() => void}
       */
      subscribe(name, callback) {
        const id = random();
        context?.log.info("subscribing", name);
        send(
          new SubscriptionRequest({
            subscriptionName: name,
            featureName,
            id
          })
        );
        const handler = (e) => {
          context?.log.info("received subscription response", e.detail);
          const subscriptionEvent = SubscriptionResponse.create(e.detail);
          if (subscriptionEvent) {
            const { id: eventId, params } = subscriptionEvent;
            if (eventId === id) {
              callback(params);
            }
          }
        };
        const type = appendToken(SubscriptionResponse.NAME + "-" + id);
        captured.addEventListener(type, handler);
        return () => {
          captured.removeEventListener(type, handler);
          const evt = new SubscriptionUnsubscribe({ id });
          send(evt);
        };
      }
    };
  }

  // src/features/navigator-interface.js
  var store = {};
  var NavigatorInterface = class extends ContentFeature {
    /**
     * @param {NavigatorInterfaceArgs} args
     */
    load(args) {
      if (this.matchConditionalFeatureSetting("privilegedDomains").length) {
        this.injectNavigatorInterface(args);
      }
    }
    /**
     * @param {NavigatorInterfaceArgs} args
     */
    init(args) {
      this.injectNavigatorInterface(args);
    }
    /**
     * @param {NavigatorInterfaceArgs} args
     */
    injectNavigatorInterface(args) {
      try {
        if (!args.platform || !args.platform.name) {
          return;
        }
        if (navigator.duckduckgo?.platform) {
          return;
        }
        const target = ensureNavigatorDuckDuckGo({
          defineProperty: this.defineProperty.bind(this)
        });
        const context = this;
        this.defineProperty(target, "platform", {
          value: args.platform.name,
          enumerable: true,
          configurable: false,
          writable: false
        });
        this.defineProperty(target, "isDuckDuckGo", {
          value: () => DDGPromise.resolve(true),
          enumerable: true,
          configurable: false,
          writable: false
        });
        const createMessageBridge = (featureName) => {
          const existingBridge = store[featureName];
          if (existingBridge) return existingBridge;
          const bridge = createPageWorldBridge(featureName, args.messageSecret, context);
          store[featureName] = bridge;
          return bridge;
        };
        this.defineProperty(target, "createMessageBridge", {
          value: createMessageBridge,
          enumerable: true,
          configurable: false,
          writable: false
        });
      } catch {
      }
    }
  };

  // src/features/element-hiding.js
  var adLabelStrings = [];
  var parser = new DOMParser();
  var hiddenElements = /* @__PURE__ */ new WeakMap();
  var modifiedElements = /* @__PURE__ */ new WeakMap();
  var appliedRules = /* @__PURE__ */ new Set();
  var shouldInjectStyleTag = false;
  var styleTagInjected = false;
  var mediaAndFormSelectors = "video,canvas,embed,object,audio,map,form,input,textarea,select,option,button";
  var emptyCheck = "domParser";
  var compactAdLabels = [];
  var adLabelTextLimit = 1;
  var hideTimeouts = [0, 100, 300, 500, 1e3, 2e3, 3e3];
  var unhideTimeouts = [1250, 2250, 3e3];
  var featureInstance;
  function hasSelector(rule) {
    return "selector" in rule;
  }
  function collapseDomNode(element, rule, previousElement) {
    if (!element) {
      return;
    }
    const type = rule.type;
    const alreadyHidden = hiddenElements.has(element);
    const alreadyModified = modifiedElements.has(element) && modifiedElements.get(element) === rule.type;
    if (alreadyHidden || alreadyModified) {
      return;
    }
    switch (type) {
      case "hide":
        hideNode(element);
        break;
      case "hide-empty":
        if (isDomNodeEmpty(element)) {
          hideNode(element);
          appliedRules.add(rule);
        }
        break;
      case "closest-empty":
        if (isDomNodeEmpty(element)) {
          collapseDomNode(element.parentNode, rule, element);
        } else if (previousElement) {
          hideNode(previousElement);
          appliedRules.add(rule);
        }
        break;
      case "modify-attr":
        modifyAttribute(element, rule.values);
        break;
      case "modify-style":
        modifyStyle(element, rule.values);
        break;
      default:
        break;
    }
  }
  function expandNonEmptyDomNode(element, rule) {
    if (!element) {
      return;
    }
    const type = rule.type;
    const alreadyHidden = hiddenElements.has(element);
    switch (type) {
      case "hide":
        break;
      case "hide-empty":
      case "closest-empty":
        if (alreadyHidden && !isDomNodeEmpty(element)) {
          unhideNode(element);
        } else if (type === "closest-empty") {
          expandNonEmptyDomNode(element.parentNode, rule);
        }
        break;
      default:
        break;
    }
  }
  function hideNode(element) {
    const cachedDisplayProperties = {
      display: element.style.display,
      "min-height": element.style.minHeight,
      height: element.style.height
    };
    hiddenElements.set(element, cachedDisplayProperties);
    element.style.setProperty("display", "none", "important");
    element.style.setProperty("min-height", "0px", "important");
    element.style.setProperty("height", "0px", "important");
    element.hidden = true;
    featureInstance.addDebugFlag();
  }
  function unhideNode(element) {
    const cachedDisplayProperties = hiddenElements.get(element);
    if (!cachedDisplayProperties) {
      return;
    }
    for (const prop in cachedDisplayProperties) {
      element.style.setProperty(prop, cachedDisplayProperties[prop]);
    }
    hiddenElements.delete(element);
    element.hidden = false;
  }
  var ElementPrototype = globalThis.Element?.prototype;
  var readFirstChild = captureGetter(NodePrototype, "firstChild");
  var readNextSibling = captureGetter(NodePrototype, "nextSibling");
  var readParentNode = captureGetter(NodePrototype, "parentNode");
  var readNodeType = captureGetter(NodePrototype, "nodeType");
  var readLocalName = captureGetter(ElementPrototype, "localName");
  var readTextData = captureGetter(globalThis.CharacterData?.prototype, "data");
  var readHidden = captureGetter(globalThis.HTMLElement?.prototype, "hidden");
  var readFrameSrc = captureGetter(globalThis.HTMLIFrameElement?.prototype, "src");
  var nativeMatches = ElementPrototype?.matches;
  var TEXT_NODE = 3;
  var ELEMENT_NODE = 1;
  var walkSkippedTags = /* @__PURE__ */ new Set(["base", "link", "meta", "script", "style", "template", "title", "desc", "noscript"]);
  var voidTags = /* @__PURE__ */ new Set([
    "area",
    "base",
    "basefont",
    "bgsound",
    "br",
    "col",
    "embed",
    "frame",
    "hr",
    "img",
    "input",
    "keygen",
    "link",
    "meta",
    "param",
    "source",
    "track",
    "wbr"
  ]);
  var MAX_WALK_NODES = 1e4;
  function compactText(text2) {
    return text2.replace(/\s+/g, " ").trim().toLocaleLowerCase().replace(/:$/, "");
  }
  function isContentElement(el, localName) {
    const matches = nativeMatches ? ReflectApply(nativeMatches, el, [mediaAndFormSelectors]) : el.matches(mediaAndFormSelectors);
    if (matches) return true;
    if (localName === "iframe") {
      return !(readHidden(el) || readFrameSrc(el) === "about:blank");
    }
    return false;
  }
  function walkForContent(root, maxText) {
    let text2 = "";
    let cap = maxText;
    let visited = 0;
    let climbs = 0;
    let current = root;
    while (current) {
      if (++visited > MAX_WALK_NODES) return { content: true, text: text2 };
      let descend = false;
      const nodeType = readNodeType(current);
      if (nodeType === TEXT_NODE) {
        text2 += readTextData(current);
        if (text2.length > cap) {
          if (compactText(text2).length > maxText) return { content: true, text: text2 };
          cap = text2.length * 2;
        }
      } else if (nodeType === ELEMENT_NODE) {
        const el = (
          /** @type {Element} */
          current
        );
        const localName = readLocalName(el);
        if (localName === "br") {
          text2 += " ";
        } else if (!walkSkippedTags.has(localName)) {
          if (isContentElement(el, localName)) return { content: true, text: text2 };
          descend = !voidTags.has(localName) && readFirstChild(el) !== null;
        }
      }
      if (descend) {
        current = readFirstChild(current);
        continue;
      }
      if (current === root) break;
      while (current && readNextSibling(current) === null) {
        if (++climbs > MAX_WALK_NODES) return { content: true, text: text2 };
        current = readParentNode(current);
        if (!current || current === root) current = null;
      }
      if (current) current = readNextSibling(current);
    }
    return { content: false, text: text2 };
  }
  function isDomNodeEmptyWalk(node) {
    if (node.tagName === "BODY") {
      return false;
    }
    try {
      const found = walkForContent(node, adLabelTextLimit);
      if (found.content) return false;
      const visibleText = compactText(found.text);
      if (visibleText !== "" && !compactAdLabels.includes(visibleText)) return false;
      const visibleImages = [...node.querySelectorAll("img,svg")].some((image) => {
        return image.getBoundingClientRect().width > 20 || image.getBoundingClientRect().height > 20;
      });
      return !visibleImages;
    } catch {
      return false;
    }
  }
  function isDomNodeEmpty(node) {
    if (emptyCheck === "walk") {
      return isDomNodeEmptyWalk(node);
    }
    return isDomNodeEmptyParser(node);
  }
  function isDomNodeEmptyParser(node) {
    if (node.tagName === "BODY") {
      return false;
    }
    const parsedNode = parser.parseFromString(node.outerHTML, "text/html").documentElement;
    parsedNode.querySelectorAll("base,link,meta,script,style,template,title,desc").forEach((el) => {
      el.remove();
    });
    const visibleText = parsedNode.innerText.trim().toLocaleLowerCase().replace(/:$/, "");
    const mediaAndFormContent = parsedNode.querySelector(mediaAndFormSelectors);
    const frameElements = [...parsedNode.querySelectorAll("iframe")];
    const imageElements = [...node.querySelectorAll("img,svg")];
    const noFramesWithContent = frameElements.every((frame) => {
      return frame.hidden || frame.src === "about:blank";
    });
    const visibleImages = imageElements.some((image) => {
      return image.getBoundingClientRect().width > 20 || image.getBoundingClientRect().height > 20;
    });
    if ((visibleText === "" || adLabelStrings.includes(visibleText)) && mediaAndFormContent === null && noFramesWithContent && !visibleImages) {
      return true;
    }
    return false;
  }
  function modifyAttribute(element, values) {
    values.forEach((item) => {
      element.setAttribute(item.property, item.value);
    });
    modifiedElements.set(element, "modify-attr");
  }
  function modifyStyle(element, values) {
    values.forEach((item) => {
      element.style.setProperty(item.property, item.value, "important");
    });
    modifiedElements.set(element, "modify-style");
  }
  function extractTimeoutRules(rules) {
    if (!shouldInjectStyleTag) {
      return rules;
    }
    const strictHideRules = [];
    const timeoutRules = [];
    rules.forEach((rule) => {
      if (rule.type === "hide") {
        strictHideRules.push(rule);
      } else {
        timeoutRules.push(rule);
      }
    });
    injectStyleTag(strictHideRules);
    return timeoutRules;
  }
  function injectStyleTag(rules) {
    if (styleTagInjected) {
      return;
    }
    let selector = "";
    rules.forEach((rule, i) => {
      if (i !== rules.length - 1) {
        selector = selector.concat(rule.selector, ",");
      } else {
        selector = selector.concat(rule.selector);
      }
    });
    const styleTagProperties = "display:none!important;min-height:0!important;height:0!important;";
    const styleTagContents = `${forgivingSelector(selector)} {${styleTagProperties}}`;
    injectGlobalStyles(styleTagContents);
    styleTagInjected = true;
  }
  function hideAdNodes(rules) {
    const document2 = globalThis.document;
    rules.filter(hasSelector).forEach((rule) => {
      let matchingElementArray;
      try {
        matchingElementArray = [...document2.querySelectorAll(querySelectorFor(rule.selector))];
      } catch {
        return;
      }
      matchingElementArray.forEach((element) => {
        collapseDomNode(element, rule);
      });
    });
  }
  function unhideLoadedAds() {
    const document2 = globalThis.document;
    appliedRules.forEach((rule) => {
      let matchingElementArray;
      try {
        matchingElementArray = [...document2.querySelectorAll(querySelectorFor(rule.selector))];
      } catch {
        return;
      }
      matchingElementArray.forEach((element) => {
        expandNonEmptyDomNode(element, rule);
      });
    });
  }
  function forgivingSelector(selector) {
    return `:is(${selector})`;
  }
  function querySelectorFor(selector) {
    return selector.includes(",") ? forgivingSelector(selector) : selector;
  }
  var ElementHiding = class extends ContentFeature {
    init() {
      featureInstance = this;
      if (isBeingFramed()) {
        return;
      }
      let activeRules;
      const globalRules = this.getFeatureSetting("rules");
      adLabelStrings = this.getFeatureSetting("adLabelStrings") || [];
      shouldInjectStyleTag = this.getFeatureSetting("useStrictHideStyleTag") || false;
      hideTimeouts = this.getFeatureSetting("hideTimeouts") || hideTimeouts;
      unhideTimeouts = this.getFeatureSetting("unhideTimeouts") || unhideTimeouts;
      mediaAndFormSelectors = this.getFeatureSetting("mediaAndFormSelectors");
      emptyCheck = this.getFeatureSetting("emptyCheck") ?? "domParser";
      compactAdLabels = adLabelStrings.map((label) => compactText(label));
      adLabelTextLimit = compactAdLabels.reduce((max, label) => Math.max(max, label.length), 0) + 1;
      if (!mediaAndFormSelectors) {
        mediaAndFormSelectors = "video,canvas,embed,object,audio,map,form,input,textarea,select,option,button";
      }
      if (shouldInjectStyleTag) {
        shouldInjectStyleTag = this.matchConditionalFeatureSetting("styleTagExceptions").length === 0;
      }
      const activeDomainRules = this.matchConditionalFeatureSetting("domains").flatMap((item) => {
        return Array.isArray(item.rules) ? (
          /** @type {ElementHidingRule[]} */
          item.rules
        ) : [];
      });
      const overrideRules = activeDomainRules.filter(
        /** @returns {rule is ElementHidingRuleHide} */
        (rule) => rule.type === "override"
      );
      const disableDefault = activeDomainRules.some((rule) => {
        return rule.type === "disable-default";
      });
      if (disableDefault) {
        activeRules = activeDomainRules.filter((rule) => {
          return rule.type !== "disable-default";
        });
      } else {
        activeRules = activeDomainRules.concat(globalRules);
      }
      overrideRules.forEach((override) => {
        activeRules = activeRules.filter((rule) => {
          return !hasSelector(rule) || rule.selector !== override.selector;
        });
      });
      const applyRules = this.applyRules.bind(this);
      if (document.readyState === "loading") {
        window.addEventListener("DOMContentLoaded", () => {
          applyRules(activeRules);
        });
      } else {
        applyRules(activeRules);
      }
      this.activeRules = activeRules;
    }
    urlChanged() {
      if (this.activeRules) {
        this.applyRules(this.activeRules);
      }
    }
    /**
     * Apply relevant hiding rules to page at set intervals
     * @param {ElementHidingRule[]} rules
     */
    applyRules(rules) {
      const timeoutRules = extractTimeoutRules(rules);
      const clearCacheTimer = unhideTimeouts.concat(hideTimeouts).reduce((a2, b2) => Math.max(a2, b2), 0) + 100;
      hideTimeouts.forEach((timeout) => {
        setTimeout(() => {
          hideAdNodes(timeoutRules);
        }, timeout);
      });
      unhideTimeouts.forEach((timeout) => {
        setTimeout(() => {
          unhideLoadedAds(timeoutRules);
        }, timeout);
      });
      setTimeout(() => {
        appliedRules = /* @__PURE__ */ new Set();
        hiddenElements = /* @__PURE__ */ new WeakMap();
        modifiedElements = /* @__PURE__ */ new WeakMap();
      }, clearCacheTimer);
    }
  };

  // src/features/exception-handler.js
  var ExceptionHandler = class extends ContentFeature {
    init() {
      const handleUncaughtException = (e) => {
        postDebugMessage(
          "jsException",
          {
            documentUrl: document.location.href,
            message: e.message,
            filename: e.filename,
            lineno: e.lineno,
            colno: e.colno,
            stack: e.error?.stack
          },
          true
        );
        this.addDebugFlag();
      };
      globalThis.addEventListener("error", handleUncaughtException);
    }
  };

  // src/features/api-manipulation.js
  var ApiManipulation = class extends ContentFeature {
    constructor() {
      super(...arguments);
      __publicField(this, "listenForUrlChanges", true);
    }
    init() {
      const apiChanges = this.getFeatureSetting("apiChanges");
      if (apiChanges) {
        const scopes = objectKeys(apiChanges).sort();
        const failedScopes = [];
        for (const scope of scopes) {
          if (failedScopes.some((failed) => scope.startsWith(`${failed}.`))) {
            continue;
          }
          const change = apiChanges[scope];
          if (!this.checkIsValidAPIChange(change)) {
            failedScopes.push(scope);
            continue;
          }
          try {
            this.applyApiChange(scope, change);
          } catch (e) {
            failedScopes.push(scope);
            this.log.error(`Failed to apply change to ${scope}:`, e);
          }
        }
      }
    }
    urlChanged() {
      this.init();
    }
    /**
     * Checks if the config API change is valid.
     * @param {any} change
     * @returns {change is APIChange}
     */
    checkIsValidAPIChange(change) {
      if (typeof change !== "object") {
        return false;
      }
      if (change.type === "remove") {
        return true;
      }
      if (change.type === "descriptor") {
        if ("enumerable" in change && typeof change.enumerable !== "boolean") {
          return false;
        }
        if ("configurable" in change && typeof change.configurable !== "boolean") {
          return false;
        }
        if ("define" in change && typeof change.define !== "boolean") {
          return false;
        }
        const hasGetterValue = typeof change.getterValue !== "undefined";
        const hasSetterValue = typeof change.setterValue !== "undefined";
        const hasValue = typeof change.value !== "undefined";
        const isAccessorShape = hasGetterValue || hasSetterValue;
        const isValueShape = hasValue;
        return isAccessorShape !== isValueShape;
      }
      return false;
    }
    // TODO move this to schema definition imported from the privacy-config
    // Additionally remove checkIsValidAPIChange when this change happens.
    // See: https://app.asana.com/0/1201614831475344/1208715421518231/f
    /**
     * @typedef {Object} APIChange
     * @property {"remove"|"descriptor"} type
     * @property {import('../utils.js').ConfigSetting} [getterValue] - The value returned from a getter.
     * @property {import('../utils.js').ConfigSetting} [setterValue] - The function invoked when the property is assigned. Used alongside (or instead of) getterValue to override accessor-style properties such as event handlers (e.g., `MediaDevices.prototype.ondevicechange`).
     * @property {import('../utils.js').ConfigSetting} [value] - The value assigned to a value descriptor, including methods.
     * @property {boolean} [enumerable] - Whether the property is enumerable.
     * @property {boolean} [configurable] - Whether the property is configurable.
     * @property {boolean} [define] - When true, define a new own property if the key is absent from `api` and its entire prototype chain. When false (default), skip changes for properties that do not exist at all; override own properties via `wrapProperty`; override inherited properties by shadow-defining an own property on `api`.
     */
    /**
     * Applies a change to DOM APIs.
     * @param {string} scope
     * @param {APIChange} change
     * @returns {void}
     */
    applyApiChange(scope, change) {
      const response = this.getGlobalObject(scope);
      if (!response) {
        return;
      }
      const [obj, key] = response;
      if (change.type === "remove") {
        this.removeApiMethod(obj, key);
      } else if (change.type === "descriptor") {
        this.wrapApiDescriptor(obj, key, change);
      }
    }
    /**
     * Removes a method from an API.
     * @param {object} api
     * @param {string} key
     */
    removeApiMethod(api, key) {
      try {
        if (hasOwnProperty.call(api, key)) {
          delete api[key];
        }
      } catch (e) {
      }
    }
    /**
     * Wraps a property with descriptor.
     * @param {object} api
     * @param {string} key
     * @param {APIChange} change
     */
    wrapApiDescriptor(api, key, change) {
      const getterValue = change.getterValue;
      const setterValue = change.setterValue;
      const value = change.value;
      const descriptorKind = getterValue !== void 0 || setterValue !== void 0 ? "getter" : value !== void 0 ? "value" : void 0;
      const configSetting = descriptorKind === "getter" ? getterValue : value;
      if (!descriptorKind || descriptorKind === "value" && configSetting === void 0) {
        return;
      }
      const descriptor = this.createApiDescriptor(descriptorKind, configSetting, change);
      const origDescriptor = this.findPropertyDescriptor(api, key);
      if (!origDescriptor) {
        if (change.define === true) {
          this.defineProperty(api, key, this.createDefineDescriptor(descriptor, descriptorKind));
        }
        return;
      }
      if (descriptorKind === "value") {
        const valueDescriptor = (
          /** @type {{ value?: any }} */
          descriptor
        );
        if (typeof valueDescriptor.value === "function" && typeof origDescriptor.value === "function") {
          valueDescriptor.value = this.maskMethodReplacement(valueDescriptor.value, origDescriptor.value);
        }
      } else if (descriptorKind === "getter") {
        const accessorDescriptor = (
          /** @type {{ get?: () => any, set?: (v: any) => void }} */
          descriptor
        );
        if (typeof accessorDescriptor.set === "function" && typeof origDescriptor.set === "function") {
          accessorDescriptor.set = /** @type {(v: any) => void} */
          this.maskMethodReplacement(accessorDescriptor.set, origDescriptor.set);
        }
      }
      if (hasOwnProperty.call(api, key)) {
        this.wrapProperty(api, key, descriptor);
      } else {
        const merged = mergePropertyDescriptors(origDescriptor, descriptor);
        if (merged) {
          this.defineProperty(api, key, merged);
        }
      }
    }
    /**
     * Returns the property descriptor for `key` on `obj` or an ancestor in its prototype chain.
     * @param {object} obj
     * @param {string} key
     * @returns {PropertyDescriptor | undefined}
     */
    findPropertyDescriptor(obj, key) {
      let current = obj;
      while (current) {
        const descriptor = getOwnPropertyDescriptor(current, key);
        if (descriptor) {
          return descriptor;
        }
        current = Object.getPrototypeOf(current);
      }
      return void 0;
    }
    /**
     * Wraps a config-supplied function so its observable identity (`toString`,
     * `toString.toString`, `name`, `length`) mirrors the original DOM method it is
     * replacing. The call itself still executes the configured replacement.
     *
     * Note: `processAttr` may return a shared function (e.g. `functionMap.noop`),
     * so we always create a fresh wrapper before redefining `name`/`length` to
     * avoid mutating module-level singletons.
     *
     * @param {Function} replacementFn - configured replacement to invoke
     * @param {Function} origFn - original DOM method we are masking against
     * @returns {Function}
     */
    maskMethodReplacement(replacementFn, origFn) {
      const wrapper = function() {
        return ReflectApply(replacementFn, this, arguments);
      };
      objectDefineProperty(wrapper, "name", { value: origFn.name, configurable: true });
      objectDefineProperty(wrapper, "length", { value: origFn.length, configurable: true });
      return wrapToString(wrapper, origFn);
    }
    /**
     * @param {'getter' | 'value'} descriptorKind
     * @param {import('../utils.js').ConfigSetting | import('../utils.js').ConfigSetting[] | undefined} configSetting
     * @param {APIChange} change
     * @returns {Partial<import('../wrapper-utils.js').StrictPropertyDescriptor>}
     */
    createApiDescriptor(descriptorKind, configSetting, change) {
      let descriptor;
      if (descriptorKind === "value") {
        const valueSetting = (
          /** @type {import('../utils.js').ConfigSetting | import('../utils.js').ConfigSetting[]} */
          configSetting
        );
        descriptor = { value: processAttr(valueSetting, void 0) };
      } else {
        descriptor = {};
        if (configSetting !== void 0) {
          const getterSetting = configSetting;
          descriptor.get = () => processAttr(getterSetting, void 0);
        }
        if (change.setterValue !== void 0) {
          const setterSetting = (
            /** @type {import('../utils.js').ConfigSetting} */
            change.setterValue
          );
          descriptor.set = function setter(v2) {
            const fn = processAttr(setterSetting, void 0);
            if (typeof fn === "function") {
              ReflectApply(fn, this, [v2]);
            }
          };
        }
      }
      if ("enumerable" in change) {
        descriptor.enumerable = change.enumerable;
      }
      if ("configurable" in change) {
        descriptor.configurable = change.configurable;
      }
      return (
        /** @type {Partial<import('../wrapper-utils.js').StrictPropertyDescriptor>} */
        descriptor
      );
    }
    /**
     * @param {Partial<import('../wrapper-utils.js').StrictPropertyDescriptor>} descriptor
     * @param {'getter' | 'value'} descriptorKind
     * @returns {import('../wrapper-utils.js').StrictPropertyDescriptor}
     */
    createDefineDescriptor(descriptor, descriptorKind) {
      if (descriptorKind === "value") {
        const valueDescriptor = (
          /** @type {{ value: any, enumerable?: boolean, configurable?: boolean }} */
          descriptor
        );
        return {
          value: valueDescriptor.value,
          writable: true,
          enumerable: typeof valueDescriptor.enumerable !== "boolean" ? true : valueDescriptor.enumerable,
          configurable: typeof valueDescriptor.configurable !== "boolean" ? true : valueDescriptor.configurable
        };
      }
      const getterDescriptor = (
        /** @type {{ get?: () => any, set?: (v: any) => void, enumerable?: boolean, configurable?: boolean }} */
        descriptor
      );
      const result = {
        enumerable: typeof getterDescriptor.enumerable !== "boolean" ? true : getterDescriptor.enumerable,
        configurable: typeof getterDescriptor.configurable !== "boolean" ? true : getterDescriptor.configurable
      };
      if (typeof getterDescriptor.get === "function") {
        result.get = getterDescriptor.get;
      }
      if (typeof getterDescriptor.set === "function") {
        result.set = getterDescriptor.set;
      }
      return result;
    }
    /**
     * Looks up a global object from a scope, e.g. 'Navigator.prototype'.
     * @param {string} scope the scope of the object to get to.
     * @returns {[object, string]|null} the object at the scope.
     */
    getGlobalObject(scope) {
      const parts = scope.split(".");
      const lastPart = parts.pop();
      if (!lastPart) {
        return null;
      }
      let obj = window;
      for (const part of parts) {
        obj = obj[part];
        if (!obj) {
          return null;
        }
      }
      return [obj, lastPart];
    }
  };

  // src/features/web-compat.js
  function windowSizingFix() {
    if (window.outerHeight !== 0 && window.outerWidth !== 0) {
      return;
    }
    window.outerHeight = window.innerHeight;
    window.outerWidth = window.innerWidth;
  }
  var MSG_WEB_SHARE = "webShare";
  var MSG_PERMISSIONS_QUERY = "permissionsQuery";
  var MSG_SCREEN_LOCK = "screenLock";
  var MSG_SCREEN_UNLOCK = "screenUnlock";
  var MSG_DEVICE_ENUMERATION = "deviceEnumeration";
  var MSG_PASSKEY_USED = "passkeyUsed";
  var MSG_PASSKEY_FAILED = "passkeyFailed";
  var CREDENTIAL_TYPE_PUBLIC_KEY = "public-key";
  var PASSKEY_ERROR_OTHER = "Other";
  function canShare(data) {
    if (typeof data !== "object") return false;
    data = Object.assign({}, data);
    for (const key of ["url", "title", "text", "files"]) {
      if (data[key] === void 0 || data[key] === null) {
        delete data[key];
      }
    }
    if (!("url" in data) && !("title" in data) && !("text" in data)) return false;
    if ("files" in data) {
      if (!(Array.isArray(data.files) || data.files instanceof FileList)) return false;
      if (data.files.length > 0) return false;
    }
    if ("title" in data && typeof data.title !== "string") return false;
    if ("text" in data && typeof data.text !== "string") return false;
    if ("url" in data) {
      if (typeof data.url !== "string") return false;
      try {
        const url = new URL2(data.url, location.href);
        if (url.protocol !== "http:" && url.protocol !== "https:") return false;
      } catch (err) {
        return false;
      }
    }
    return true;
  }
  var _hasChangeListener;
  var PermissionStatus = class extends EventTarget {
    constructor(name, state) {
      super();
      __privateAdd(this, _hasChangeListener, false);
      this.name = name;
      this.state = state;
      this.onchange = null;
    }
    get hasChangeListener() {
      return __privateGet(this, _hasChangeListener);
    }
    addEventListener(type, callback, options) {
      if (type === "change") __privateSet(this, _hasChangeListener, true);
      super.addEventListener(type, callback, options);
    }
  };
  _hasChangeListener = new WeakMap();
  function cleanShareData(data) {
    const dataToSend = {};
    for (const key of ["title", "text", "url"]) {
      if (key in data) dataToSend[key] = data[key];
    }
    if ("url" in data) {
      dataToSend.url = new URL2(data.url, location.href).href;
    }
    if ("url" in dataToSend && "text" in dataToSend) {
      dataToSend.text = `${dataToSend.text} ${dataToSend.url}`;
      delete dataToSend.url;
    }
    if (!("url" in dataToSend) && !("text" in dataToSend)) {
      dataToSend.text = "";
    }
    return dataToSend;
  }
  var _activeShareRequest, _activeScreenLockRequest, _webNotifications, _permissionPollingTimer;
  var WebCompat = class extends ContentFeature {
    constructor() {
      super(...arguments);
      /** @type {Promise<{failure?: {name: string, message: string}}> | null} */
      __privateAdd(this, _activeShareRequest, null);
      /** @type {Promise<{failure?: {name: string, message: string}}> | null} */
      __privateAdd(this, _activeScreenLockRequest, null);
      /** @type {Map<string, object>} */
      __privateAdd(this, _webNotifications, /* @__PURE__ */ new Map());
      /** @type {ReturnType<typeof setTimeout> | undefined} */
      __privateAdd(this, _permissionPollingTimer);
      // Opt in to receive configuration updates from initial ping responses
      __publicField(this, "listenForConfigUpdates", true);
    }
    init() {
      if (this.getFeatureSettingEnabled("windowSizing")) {
        windowSizingFix();
      }
      if (this.getFeatureSettingEnabled("navigatorCredentials")) {
        this.navigatorCredentialsFix();
      }
      if (this.getFeatureSettingEnabled("passkeyDetection")) {
        this.passkeyDetectionFix();
      }
      if (this.getFeatureSettingEnabled("safariObject")) {
        this.safariObjectFix();
      }
      if (this.getFeatureSettingEnabled("messageHandlers")) {
        this.messageHandlersFix();
      }
      if (this.getFeatureSettingEnabled("notification")) {
        this.notificationFix();
      }
      if (this.getFeatureSettingEnabled("webNotifications")) {
        this.webNotificationsFix();
      }
      if (this.getFeatureSettingEnabled("permissions")) {
        const settings = this.getFeatureSetting("permissions");
        this.permissionsFix(settings);
      }
      if (this.getFeatureSettingEnabled("cleanIframeValue")) {
        this.cleanIframeValue();
      }
      if (this.getFeatureSettingEnabled("mediaSession")) {
        this.mediaSessionFix();
      }
      if (this.getFeatureSettingEnabled("presentation")) {
        this.presentationFix();
      }
      if (this.getFeatureSettingEnabled("applePayPaymentRequest")) {
        this.applePayPaymentRequestFix();
      }
      if (this.getFeatureSettingEnabled("webShare")) {
        this.shimWebShare();
      }
      if (this.getFeatureSettingEnabled("screenLock")) {
        this.screenLockFix();
      }
      if (this.getFeatureSettingEnabled("modifyLocalStorage")) {
        this.modifyLocalStorage();
      }
      if (this.getFeatureSettingEnabled("modifyCookies")) {
        this.modifyCookies();
      }
      if (this.getFeatureSettingEnabled("enumerateDevices")) {
        this.deviceEnumerationFix();
      }
      if (this.platform.name === "ios" && this.getFeatureSettingEnabled("fullscreenVideo", "enabled")) {
        this.fullscreenVideoFix();
      }
      if (this.getFeatureSettingEnabled("viewportWidthLegacy", "disabled")) {
        this.viewportWidthFix();
      }
    }
    /**
     * Handle user preference updates when merged during initialization.
     * Re-applies viewport fixes if viewport configuration has changed.
     * Used in the injectName='android-adsjs' instead of 'viewportWidthLegacy' from init.
     * @param {object} _updatedConfig - The configuration with merged user preferences
     */
    onUserPreferencesMerged(_updatedConfig) {
      if (this.getFeatureSettingEnabled("viewportWidth")) {
        this.viewportWidthFix();
      }
    }
    /**
     * Shim Web Share API in Android WebView
     * Note: Always verify API existence before shimming
     */
    shimWebShare() {
      if (typeof navigator.canShare === "function" || typeof navigator.share === "function") return;
      this.defineProperty(Navigator.prototype, "canShare", {
        configurable: true,
        enumerable: true,
        writable: true,
        value: canShare
      });
      this.defineProperty(Navigator.prototype, "share", {
        configurable: true,
        enumerable: true,
        writable: true,
        value: async (data) => {
          if (!canShare(data)) return Promise.reject(new TypeError("Invalid share data"));
          if (__privateGet(this, _activeShareRequest)) {
            return Promise.reject(new DOMException("Share already in progress", "InvalidStateError"));
          }
          if (!navigator.userActivation.isActive) {
            return Promise.reject(new DOMException("Share must be initiated by a user gesture", "InvalidStateError"));
          }
          const dataToSend = cleanShareData(data);
          __privateSet(this, _activeShareRequest, this.request(MSG_WEB_SHARE, dataToSend));
          let resp;
          try {
            resp = await __privateGet(this, _activeShareRequest);
          } catch (err) {
            throw new DOMException(err.message, "DataError");
          } finally {
            __privateSet(this, _activeShareRequest, null);
          }
          if (resp.failure) {
            switch (resp.failure.name) {
              case "AbortError":
              case "NotAllowedError":
              case "DataError":
                throw new DOMException(resp.failure.message, resp.failure.name);
              default:
                throw new DOMException(resp.failure.message, "DataError");
            }
          }
        }
      });
    }
    /**
     * Notification fix for adding missing API for Android WebView.
     */
    notificationFix() {
      if (window.Notification) {
        return;
      }
      const NotificationConstructor = function Notification() {
        throw new TypeError("Failed to construct 'Notification': Illegal constructor");
      };
      const wrappedNotification = wrapToString(
        NotificationConstructor,
        NotificationConstructor,
        "function Notification() { [native code] }"
      );
      this.defineProperty(window, "Notification", {
        value: wrappedNotification,
        writable: true,
        configurable: true,
        enumerable: false
      });
      this.defineProperty(window.Notification, "permission", {
        value: "denied",
        writable: false,
        configurable: true,
        enumerable: true
      });
      this.defineProperty(window.Notification, "maxActions", {
        get: () => 2,
        configurable: true,
        enumerable: true
      });
      const requestPermissionFunc = function requestPermission() {
        return Promise.resolve("denied");
      };
      const wrappedRequestPermission = wrapToString(
        requestPermissionFunc,
        requestPermissionFunc,
        "function requestPermission() { [native code] }"
      );
      this.defineProperty(window.Notification, "requestPermission", {
        value: wrappedRequestPermission,
        writable: true,
        configurable: true,
        enumerable: true
      });
    }
    /**
     * Web Notifications polyfill that communicates with native code for permission
     * management and notification display.
     */
    webNotificationsFix() {
      var _id;
      if (!globalThis.isSecureContext) {
        return;
      }
      const feature = this;
      const settings = this.getFeatureSetting("webNotifications") || {};
      const nativeEnabled = settings.nativeEnabled !== false;
      const nativeNotify = nativeEnabled ? (name, data) => feature.notify(name, data) : () => {
      };
      const nativeRequest = nativeEnabled ? (name, data) => feature.request(name, data) : () => Promise.resolve({ permission: "denied" });
      const nativeSubscribe = nativeEnabled ? (name, cb) => feature.subscribe(name, cb) : () => () => {
      };
      let permission = nativeEnabled ? "default" : "denied";
      class NotificationPolyfill {
        /**
         * @param {string} title
         * @param {NotificationOptions} [options]
         */
        constructor(title, options = {}) {
          /** @type {string} */
          __privateAdd(this, _id);
          /** @type {string} */
          __publicField(this, "title");
          /** @type {string} */
          __publicField(this, "body");
          /** @type {string} */
          __publicField(this, "icon");
          /** @type {string} */
          __publicField(this, "tag");
          /** @type {any} */
          __publicField(this, "data");
          // Event handlers
          /** @type {((this: Notification, ev: Event) => any) | null} */
          __publicField(this, "onclick", null);
          /** @type {((this: Notification, ev: Event) => any) | null} */
          __publicField(this, "onclose", null);
          /** @type {((this: Notification, ev: Event) => any) | null} */
          __publicField(this, "onerror", null);
          /** @type {((this: Notification, ev: Event) => any) | null} */
          __publicField(this, "onshow", null);
          __privateSet(this, _id, crypto.randomUUID());
          this.title = String(title);
          this.body = options.body ? String(options.body) : "";
          this.icon = options.icon ? String(options.icon) : "";
          this.tag = options.tag ? String(options.tag) : "";
          this.data = options.data;
          __privateGet(feature, _webNotifications).set(__privateGet(this, _id), this);
          nativeNotify("showNotification", {
            id: __privateGet(this, _id),
            title: this.title,
            body: this.body,
            icon: this.icon,
            tag: this.tag
          });
        }
        /**
         * @returns {'default' | 'denied' | 'granted'}
         */
        static get permission() {
          return permission;
        }
        /**
         * @param {NotificationPermissionCallback} [deprecatedCallback]
         * @returns {Promise<NotificationPermission>}
         */
        static async requestPermission(deprecatedCallback) {
          try {
            const result = await nativeRequest("requestPermission", {});
            const resultPermission = (
              /** @type {NotificationPermission} */
              result?.permission || "denied"
            );
            permission = resultPermission;
            if (deprecatedCallback) {
              deprecatedCallback(resultPermission);
            }
            return resultPermission;
          } catch (e) {
            permission = "denied";
            if (deprecatedCallback) {
              deprecatedCallback("denied");
            }
            return "denied";
          }
        }
        /**
         * @returns {number}
         */
        static get maxActions() {
          return 2;
        }
        close() {
          if (!__privateGet(feature, _webNotifications).has(__privateGet(this, _id))) {
            return;
          }
          nativeNotify("closeNotification", { id: __privateGet(this, _id) });
          __privateGet(feature, _webNotifications).delete(__privateGet(this, _id));
          if (typeof this.onclose === "function") {
            try {
              this.onclose(new Event("close"));
            } catch (e) {
            }
          }
        }
      }
      _id = new WeakMap();
      const wrappedNotification = wrapFunction(NotificationPolyfill, NotificationPolyfill);
      const wrappedRequestPermission = wrapToString(
        NotificationPolyfill.requestPermission.bind(NotificationPolyfill),
        NotificationPolyfill.requestPermission,
        "function requestPermission() { [native code] }"
      );
      nativeSubscribe("notificationEvent", (data) => {
        const notification = __privateGet(this, _webNotifications).get(data.id);
        if (!notification) return;
        const eventName = `on${data.event}`;
        if (typeof notification[eventName] === "function") {
          try {
            notification[eventName](new Event(data.event));
          } catch (e) {
          }
        }
        if (data.event === "close") {
          __privateGet(this, _webNotifications).delete(data.id);
        }
      });
      this.defineProperty(globalThis, "Notification", {
        value: wrappedNotification,
        writable: true,
        configurable: true,
        enumerable: false
      });
      this.defineProperty(globalThis.Notification, "permission", {
        get: () => permission,
        configurable: true,
        enumerable: true
      });
      this.defineProperty(globalThis.Notification, "maxActions", {
        get: () => 2,
        configurable: true,
        enumerable: true
      });
      this.defineProperty(globalThis.Notification, "requestPermission", {
        value: wrappedRequestPermission,
        writable: true,
        configurable: true,
        enumerable: true
      });
    }
    cleanIframeValue() {
      function cleanValueData(val) {
        const clone = Object.assign({}, val);
        const deleteKeys = ["iframeProto", "iframeData", "remap"];
        for (const key of deleteKeys) {
          if (key in clone) {
            delete clone[key];
          }
        }
        val.iframeData = clone;
        return val;
      }
      window.XMLHttpRequest.prototype.send = new Proxy(window.XMLHttpRequest.prototype.send, {
        apply(target, thisArg, args) {
          const body = args[0];
          const cleanKey = "bi_wvdp";
          if (body && typeof body === "string" && body.includes(cleanKey)) {
            const parts = body.split("&").map((part) => {
              return part.split("=");
            });
            if (parts.length > 0) {
              parts.forEach((part) => {
                if (part[0] === cleanKey) {
                  const val = JSON.parse(decodeURIComponent(part[1]));
                  part[1] = encodeURIComponent(JSON.stringify(cleanValueData(val)));
                }
              });
              args[0] = parts.map((part) => {
                return part.join("=");
              }).join("&");
            }
          }
          return Reflect.apply(target, thisArg, args);
        }
      });
    }
    /**
     * Handles permission query with native messaging support.
     * @param {Object} query - The permission query object
     * @param {Object} settings - The permission settings
     * @returns {Promise<PermissionStatus|null>} - Returns PermissionStatus if handled, null to fall through
     */
    async handlePermissionQuery(query, settings) {
      if (!query?.name || !settings?.supportedPermissions?.[query.name]?.native) {
        return null;
      }
      try {
        const permSetting = settings.supportedPermissions[query.name];
        const returnName = permSetting.name || query.name;
        const response = await this.messaging.request(MSG_PERMISSIONS_QUERY, query);
        const returnStatus = response.state || "prompt";
        return new PermissionStatus(returnName, returnStatus);
      } catch (err) {
        return null;
      }
    }
    /**
     * Polls native messaging once per second (up to 30s) to detect when a
     * permission was granted/denied by the user, so the PermissionStatus change
     * event can be dispatched.
     *
     * Since there is a performance impact with polling:
     * - Only one polling timer runs at a time.
     * - Ticks are skipped until a change listener is registered.
     * - Chained setTimeout used instead of setInterval, in case the permission
     *   query message response takes longer than one second, since otherwise a
     *   change event could be dispatched twice accidentally.
     *
     * @param {PermissionStatus} status
     * @param {Object} query
     */
    pollForPermissionChange(status, query) {
      if (__privateGet(this, _permissionPollingTimer)) {
        return;
      }
      let remaining = 30;
      const tick = async () => {
        let statusChanged = false;
        if (status.hasChangeListener || typeof status.onchange === "function") {
          try {
            const { state } = await this.messaging.request(MSG_PERMISSIONS_QUERY, query);
            if (state && state !== "prompt") {
              status.state = state;
              status.dispatchEvent(new Event("change"));
              if (typeof status.onchange === "function") {
                try {
                  status.onchange(new Event("change"));
                } catch (e) {
                }
              }
              statusChanged = true;
            }
          } catch {
          }
        }
        if (!statusChanged && remaining-- > 0) {
          __privateSet(this, _permissionPollingTimer, setTimeout(tick, 1e3));
        } else {
          __privateSet(this, _permissionPollingTimer, void 0);
        }
      };
      __privateSet(this, _permissionPollingTimer, setTimeout(tick, 1e3));
    }
    permissionsPresentFix(settings) {
      const originalQuery = window.navigator.permissions.query;
      if (typeof originalQuery !== "function") {
        return;
      }
      const wrappedQuery = new Proxy(originalQuery, {
        apply: async (target, thisArg, args) => {
          this.addDebugFlag();
          const query = args[0];
          if (query?.name && settings?.supportedPermissions?.[query.name]?.native) {
            const result = await this.handlePermissionQuery(query, settings);
            if (result) {
              if (result.state === "prompt") {
                this.pollForPermissionChange(result, query);
              }
              return result;
            }
          }
          return Reflect.apply(target, thisArg, args);
        }
      });
      Reflect.set(window.navigator.permissions, "query", wrappedQuery);
    }
    /**
     * Adds missing permissions API for Android WebView.
     */
    permissionsFix(settings) {
      if (window.navigator.permissions) {
        if (this.getFeatureSettingEnabled("permissionsPresent")) {
          this.permissionsPresentFix(settings);
        }
        return;
      }
      const permissions = {};
      permissions.query = new Proxy(
        async (query) => {
          this.addDebugFlag();
          if (!query) {
            throw new TypeError("Failed to execute 'query' on 'Permissions': 1 argument required, but only 0 present.");
          }
          if (!query.name) {
            throw new TypeError(
              "Failed to execute 'query' on 'Permissions': Failed to read the 'name' property from 'PermissionDescriptor': Required member is undefined."
            );
          }
          if (!settings.supportedPermissions || !(query.name in settings.supportedPermissions)) {
            throw new TypeError(
              `Failed to execute 'query' on 'Permissions': Failed to read the 'name' property from 'PermissionDescriptor': The provided value '${query.name}' is not a valid enum value of type PermissionName.`
            );
          }
          const result = await this.handlePermissionQuery(query, settings);
          if (result) {
            return result;
          }
          const permSetting = settings.supportedPermissions[query.name];
          const returnName = permSetting.name || query.name;
          const returnStatus = settings.permissionResponse || "prompt";
          return Promise.resolve(new PermissionStatus(returnName, returnStatus));
        },
        {
          get(target, name) {
            return Reflect.get(target, name);
          }
        }
      );
      window.navigator.permissions = permissions;
    }
    /**
     * Fixes screen lock/unlock APIs for Android WebView.
     * Uses wrapProperty to match original property descriptors.
     */
    screenLockFix() {
      const validOrientations = [
        "any",
        "natural",
        "landscape",
        "portrait",
        "portrait-primary",
        "portrait-secondary",
        "landscape-primary",
        "landscape-secondary",
        "unsupported"
      ];
      this.wrapProperty(globalThis.ScreenOrientation.prototype, "lock", {
        value: async (requestedOrientation) => {
          if (!requestedOrientation) {
            return Promise.reject(
              new TypeError("Failed to execute 'lock' on 'ScreenOrientation': 1 argument required, but only 0 present.")
            );
          }
          if (!validOrientations.includes(requestedOrientation)) {
            return Promise.reject(
              new TypeError(
                `Failed to execute 'lock' on 'ScreenOrientation': The provided value '${requestedOrientation}' is not a valid enum value of type OrientationLockType.`
              )
            );
          }
          if (__privateGet(this, _activeScreenLockRequest)) {
            return Promise.reject(new DOMException("Screen lock already in progress", "AbortError"));
          }
          __privateSet(this, _activeScreenLockRequest, this.messaging.request(MSG_SCREEN_LOCK, { orientation: requestedOrientation }));
          let resp;
          try {
            resp = await __privateGet(this, _activeScreenLockRequest);
          } catch (err) {
            throw new DOMException(err.message, "DataError");
          } finally {
            __privateSet(this, _activeScreenLockRequest, null);
          }
          if (resp.failure) {
            switch (resp.failure.name) {
              case "TypeError":
                return Promise.reject(new TypeError(resp.failure.message));
              case "InvalidStateError":
                return Promise.reject(new DOMException(resp.failure.message, resp.failure.name));
              default:
                return Promise.reject(new DOMException(resp.failure.message, "DataError"));
            }
          }
          return Promise.resolve();
        }
      });
      this.wrapProperty(globalThis.ScreenOrientation.prototype, "unlock", {
        value: () => {
          void this.messaging.request(MSG_SCREEN_UNLOCK, {});
        }
      });
    }
    /**
     * Add missing navigator.credentials API
     */
    navigatorCredentialsFix() {
      try {
        if ("credentials" in navigator && "get" in navigator.credentials) {
          return;
        }
        const value = {
          get() {
            return Promise.reject(new Error());
          }
        };
        this.defineProperty(Navigator.prototype, "credentials", {
          value,
          configurable: true,
          enumerable: true,
          writable: true
        });
      } catch {
      }
    }
    /**
     * Detects usage of WebAuthn passkeys (`navigator.credentials.get`/`.create` called
     * with a `publicKey` option) and notifies the native layer, purely for pixelling
     * purposes. This never mediates, delays, or alters the credential ceremony itself:
     * the original method is always invoked with the original arguments and its return
     * value (a promise) is returned to the page completely unmodified. We only attach a
     * side-channel observer to that promise to detect a successful outcome.
     *
     * This is intentionally a much lighter touch than `AutofillPasskeys`
     * (autofill-passkeys.js), which fully mediates conditional requests to drive a
     * custom credential-picker UI. Here there is no UI to replace (the platform already
     * shows its own native passkey prompt), so we only need to observe, not intercept.
     */
    passkeyDetectionFix() {
      try {
        if (typeof CredentialsContainer === "undefined" || !navigator.credentials || !(navigator.credentials instanceof CredentialsContainer) || typeof navigator.credentials.get !== "function") {
          return;
        }
        const proto = CredentialsContainer.prototype;
        this.wrapPasskeyMethod(proto, "get");
        this.wrapPasskeyMethod(proto, "create");
      } catch {
      }
    }
    /**
     * Wraps a single CredentialsContainer method (`get` or `create`) so that WebAuthn
     * (`publicKey`) calls are observed without changing behaviour.
     * @param {object} proto
     * @param {'get'|'create'} methodName
     */
    wrapPasskeyMethod(proto, methodName) {
      const feature = this;
      this.wrapMethod(proto, methodName, function(originalFn, ...args) {
        const result = originalFn.apply(this, args);
        try {
          const options = args[0];
          if (options && typeof options === "object" && options.publicKey && result && typeof result.then === "function") {
            void feature.observePasskeyResult(result, methodName);
          }
        } catch {
        }
        return result;
      });
    }
    /**
     * Observes (without consuming or altering) the outcome of a passkey ceremony and
     * notifies native with `passkeyUsed` when it resolves with a public-key credential,
     * or `passkeyFailed` when it rejects. Runs as a fire-and-forget derived promise
     * chain - it never affects the promise/value returned to the page.
     * @param {Promise<Credential | null>} resultPromise
     * @param {'get'|'create'} type
     */
    async observePasskeyResult(resultPromise, type) {
      let credential;
      try {
        credential = await resultPromise;
      } catch (e) {
        const error = this.sanitizePasskeyErrorName(e);
        try {
          this.notify(MSG_PASSKEY_FAILED, { type, error });
        } catch {
        }
        return;
      }
      try {
        if (credential && credential.type === CREDENTIAL_TYPE_PUBLIC_KEY) {
          this.notify(MSG_PASSKEY_USED, { type });
        }
      } catch {
      }
    }
    /**
     * Reduces a rejected passkey ceremony error to a bounded, non-identifying name.
     * Only a known DOMException name is forwarded; anything else (including non-Error
     * rejections) becomes 'Other'. The error message is intentionally never used.
     * @param {unknown} error
     * @returns {import('../types/web-compat.js').PasskeyFailedParams['error']}
     */
    sanitizePasskeyErrorName(error) {
      try {
        const name = (
          /** @type {{ name?: unknown }} */
          error?.name
        );
        switch (name) {
          case "NotAllowedError":
          case "SecurityError":
          case "NotSupportedError":
          case "InvalidStateError":
          case "ConstraintError":
          case "AbortError":
          case "UnknownError":
          case "EncodingError":
          case "NotReadableError":
          case "TypeError":
            return name;
          default:
            return PASSKEY_ERROR_OTHER;
        }
      } catch {
        return PASSKEY_ERROR_OTHER;
      }
    }
    safariObjectFix() {
      try {
        if (window.safari) {
          return;
        }
        this.defineProperty(window, "safari", {
          value: {},
          writable: true,
          configurable: true,
          enumerable: true
        });
        this.defineProperty(window.safari, "pushNotification", {
          value: {},
          configurable: true,
          enumerable: true
        });
        this.defineProperty(window.safari.pushNotification, "toString", {
          value: () => {
            return "[object SafariRemoteNotification]";
          },
          configurable: true,
          enumerable: true
        });
        class SafariRemoteNotificationPermission {
          constructor() {
            this.deviceToken = null;
            this.permission = "denied";
          }
        }
        this.defineProperty(window.safari.pushNotification, "permission", {
          value: () => {
            return new SafariRemoteNotificationPermission();
          },
          configurable: true,
          enumerable: true
        });
        this.defineProperty(window.safari.pushNotification, "requestPermission", {
          value: (_name, _domain, _options, callback) => {
            if (typeof callback === "function") {
              callback(new SafariRemoteNotificationPermission());
              return;
            }
            const reason = "Invalid 'callback' value passed to safari.pushNotification.requestPermission(). Expected a function.";
            throw new Error(reason);
          },
          configurable: true,
          enumerable: true
        });
      } catch {
      }
    }
    mediaSessionFix() {
      try {
        if (window.navigator.mediaSession && this.injectName !== "integration") {
          return;
        }
        class MyMediaSession {
          constructor() {
            __publicField(this, "metadata", null);
            /** @type {MediaSession['playbackState']} */
            __publicField(this, "playbackState", "none");
          }
          setActionHandler() {
          }
          async setCameraActive() {
          }
          async setMicrophoneActive() {
          }
          setPositionState() {
          }
        }
        this.shimInterface("MediaSession", MyMediaSession, {
          disallowConstructor: true,
          allowConstructorCall: false,
          wrapToString: true
        });
        this.shimProperty(Navigator.prototype, "mediaSession", new MyMediaSession(), true);
        this.shimInterface(
          "MediaMetadata",
          class {
            constructor(metadata = {}) {
              this.title = metadata.title;
              this.artist = metadata.artist;
              this.album = metadata.album;
              this.artwork = metadata.artwork;
            }
          },
          {
            disallowConstructor: false,
            allowConstructorCall: false,
            wrapToString: true
          }
        );
      } catch {
      }
    }
    presentationFix() {
      try {
        if (window.navigator.presentation && this.injectName !== "integration") {
          return;
        }
        const MyPresentation = class {
          get defaultRequest() {
            return null;
          }
          get receiver() {
            return null;
          }
        };
        this.shimInterface("Presentation", MyPresentation, {
          disallowConstructor: true,
          allowConstructorCall: false,
          wrapToString: true
        });
        this.shimInterface(
          // @ts-expect-error Presentation API is still experimental, TS types are missing
          "PresentationAvailability",
          class {
            // class definition is empty because there's no way to get an instance of it anyways
          },
          {
            disallowConstructor: true,
            allowConstructorCall: false,
            wrapToString: true
          }
        );
        this.shimInterface(
          // @ts-expect-error Presentation API is still experimental, TS types are missing
          "PresentationRequest",
          class {
            // class definition is empty because there's no way to get an instance of it anyways
          },
          {
            disallowConstructor: true,
            allowConstructorCall: false,
            wrapToString: true
          }
        );
        this.shimProperty(Navigator.prototype, "presentation", new MyPresentation(), true);
      } catch {
      }
    }
    /**
     * Lets Apple's Apple Pay JS SDK handle Apple Pay payments that a page makes with the Payment Request API.
     *
     * WebKit exposes `PaymentRequest` only together with native Apple Pay, which third-party browsers don't get.
     * Apple's SDK (`https://applepay.cdn-apple.com/jsapi/…/apple-pay-sdk.js`) replaces `ApplePaySession` with its
     * Scan Code with iPhone flow, but it takes over the Payment Request API only by wrapping an existing `PaymentRequest`.
     * Without one, a page that uses the Payment Request API fails with a `ReferenceError`.
     *
     * This adds a minimal `PaymentRequest` just before the SDK script runs, so the SDK routes Apple Pay to its own flow.
     * It also adds `PaymentRequestUpdateEvent`, which the SDK constructs when the user changes the card, coupon code,
     * shipping contact or shipping method on the iPhone.
     * For any other payment method, `show()` rejects with `NotSupportedError`, as a browser does for a method it doesn't support.
     * Pages that don't load the SDK keep their `window` unchanged.
     */
    applePayPaymentRequestFix() {
      if (!globalThis.isSecureContext || "PaymentRequest" in globalThis || "ApplePaySession" in globalThis) {
        return;
      }
      const isApplePaySDK = (node) => node instanceof HTMLScriptElement && node.src.startsWith("https://applepay.cdn-apple.com/jsapi/");
      const installPaymentRequest = () => {
        if ("PaymentRequest" in globalThis) {
          return;
        }
        const MyPaymentRequest = class extends EventTarget {
          /**
           * @param {...any} args - method data and payment details
           */
          constructor(...args) {
            if (args.length < 2) {
              throw new TypeError(`Failed to construct 'PaymentRequest': 2 arguments required, but only ${args.length} present.`);
            }
            super();
            this.id = args[1]?.id ?? crypto.randomUUID();
          }
          show() {
            return Promise.reject(new DOMException("The payment method is not supported.", "NotSupportedError"));
          }
          abort() {
            return Promise.resolve();
          }
          canMakePayment() {
            return Promise.resolve(false);
          }
        };
        this.shimInterface("PaymentRequest", MyPaymentRequest, {
          disallowConstructor: false,
          allowConstructorCall: false,
          wrapToString: true
        });
        if ("PaymentRequestUpdateEvent" in globalThis) {
          return;
        }
        const MyPaymentRequestUpdateEvent = class extends Event {
          /**
           * @param {Promise<PaymentDetailsUpdate> | PaymentDetailsUpdate} _detailsPromise
           */
          updateWith(_detailsPromise) {
          }
        };
        this.shimInterface("PaymentRequestUpdateEvent", MyPaymentRequestUpdateEvent, {
          disallowConstructor: false,
          allowConstructorCall: false,
          wrapToString: true
        });
      };
      const observer = new MutationObserver((records) => {
        for (const record of records) {
          for (const node of record.addedNodes) {
            if (isApplePaySDK(node)) {
              observer.disconnect();
              installPaymentRequest();
              return;
            }
          }
        }
      });
      observer.observe(document, { childList: true, subtree: true });
    }
    /**
     * Support for modifying localStorage entries
     */
    modifyLocalStorage() {
      const settings = this.getFeatureSetting("modifyLocalStorage");
      if (!settings || !settings.changes) return;
      settings.changes.forEach((change) => {
        if (change.action === "delete") {
          localStorage.removeItem(change.key);
        }
      });
    }
    /**
     * Support for modifying cookies
     */
    modifyCookies() {
      const settings = this.getFeatureSetting("modifyCookies");
      if (!settings || !settings.changes) return;
      settings.changes.forEach((change) => {
        if (change.action === "delete") {
          const pathValue = change.path ? `; path=${change.path}` : "";
          const domainValue = change.domain ? `; domain=${change.domain}` : "";
          document.cookie = `${change.key}=; expires=Thu, 01 Jan 1970 00:00:00 GMT${pathValue}${domainValue}`;
        }
      });
    }
    /**
     * Support for proxying `window.webkit.messageHandlers`
     */
    messageHandlersFix() {
      const settings = this.getFeatureSetting("messageHandlers");
      if (!globalThis.webkit?.messageHandlers) return;
      if (!settings) return;
      const proxy = new Proxy(globalThis.webkit.messageHandlers, {
        get(target, messageName, receiver) {
          const handlerName = String(messageName);
          if (settings.handlerStrategies.reflect.includes(handlerName)) {
            return Reflect.get(target, messageName, receiver);
          }
          if (settings.handlerStrategies.undefined.includes(handlerName)) {
            return void 0;
          }
          if (settings.handlerStrategies.polyfill.includes("*") || settings.handlerStrategies.polyfill.includes(handlerName)) {
            return {
              postMessage() {
                return Promise.resolve({});
              }
            };
          }
        }
      });
      globalThis.webkit = {
        ...globalThis.webkit,
        messageHandlers: proxy
      };
    }
    viewportWidthFix() {
      if (this._viewportWidthFixApplied) {
        return;
      }
      this._viewportWidthFixApplied = true;
      if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", () => this.viewportWidthFixInner());
      } else {
        this.viewportWidthFixInner();
      }
    }
    /**
     * create or update a viewport tag with the given content
     * @param {HTMLMetaElement|null} viewportTag
     * @param {string} forcedValue
     */
    forceViewportTag(viewportTag, forcedValue) {
      const viewportTagExists = Boolean(viewportTag);
      if (!viewportTag) {
        viewportTag = document.createElement("meta");
        viewportTag.setAttribute("name", "viewport");
      }
      viewportTag.setAttribute("content", forcedValue);
      if (!viewportTagExists) {
        document.head.appendChild(viewportTag);
      }
    }
    viewportWidthFixInner() {
      const viewportTags = document.querySelectorAll("meta[name=viewport i]");
      const viewportTag = viewportTags.length === 0 ? null : viewportTags[viewportTags.length - 1];
      const viewportContent = viewportTag?.getAttribute("content") || "";
      const viewportContentParts = viewportContent ? viewportContent.split(/,|;/) : [];
      const parsedViewportContent = viewportContentParts.map((part) => {
        const [key, value] = part.split("=").map((p) => p.trim().toLowerCase());
        return [key, value];
      });
      const { forcedDesktopValue, forcedMobileValue } = this.getFeatureSetting("viewportWidth");
      if (typeof forcedDesktopValue === "string" && this.desktopModeEnabled) {
        this.forceViewportTag(viewportTag, forcedDesktopValue);
        return;
      } else if (typeof forcedMobileValue === "string" && !this.desktopModeEnabled) {
        this.forceViewportTag(viewportTag, forcedMobileValue);
        return;
      }
      const forcedValues = {};
      if (this.forcedZoomEnabled) {
        forcedValues["initial-scale"] = 1;
        forcedValues["user-scalable"] = "yes";
        forcedValues["maximum-scale"] = 10;
      }
      if (this.getFeatureSettingEnabled("plainTextViewPort") && document.contentType === "text/plain") {
        forcedValues.width = "device-width";
        forcedValues["initial-scale"] = 1;
      } else if (!viewportTag || this.desktopModeEnabled) {
        forcedValues.width = screen.width >= 1280 ? 1280 : 980;
        forcedValues["initial-scale"] = (screen.width / forcedValues.width).toFixed(3);
        forcedValues["user-scalable"] = "yes";
        const minimumScalePart = parsedViewportContent.find(([key]) => key === "minimum-scale");
        if (minimumScalePart) {
          forcedValues["minimum-scale"] = 0;
        }
      } else {
        const widthPart = parsedViewportContent.find(([key]) => key === "width");
        const initialScalePart = parsedViewportContent.find(([key]) => key === "initial-scale");
        if (!widthPart && initialScalePart) {
          const parsedInitialScale = parseFloat(initialScalePart[1]);
          if (parsedInitialScale !== 1) {
            forcedValues.width = "device-width";
          }
        }
      }
      const newContent = [];
      Object.keys(forcedValues).forEach((key) => {
        newContent.push(`${key}=${forcedValues[key]}`);
      });
      if (newContent.length > 0) {
        parsedViewportContent.forEach(([key], idx) => {
          if (!(key in forcedValues)) {
            newContent.push(viewportContentParts[idx].trim());
          }
        });
        this.forceViewportTag(viewportTag, newContent.join(", "));
      }
    }
    /**
     * Defines a no-op `getCapabilities` shim on the given target (either an InputDeviceInfo
     * instance or a synthetic intermediate prototype). The shim is `wrapToString`-masked so
     * `Function.prototype.toString` looks native, and the descriptor matches native methods.
     * No-ops when `getCapabilities` is not exposed on InputDeviceInfo.prototype in this browser.
     * @param {object} target
     */
    defineSyntheticGetCapabilities(target) {
      if (typeof /** @type {any} */
      target.getCapabilities !== "function") return;
      const getCapabilities = function getCapabilities2() {
        return {};
      };
      this.defineProperty(target, "getCapabilities", {
        value: wrapToString(getCapabilities, getCapabilities, "function getCapabilities() { [native code] }"),
        writable: true,
        configurable: true,
        enumerable: true
      });
    }
    /**
     * Creates a valid MediaDeviceInfo or InputDeviceInfo object that passes instanceof checks
     * @param {'videoinput' | 'audioinput' | 'audiooutput'} kind - The device kind
     * @param {'syntheticPrototype' | 'instanceOwn'} [shimMode] - Where the synthetic shim
     *   for brand-checked InputDeviceInfo methods lives:
     *   - 'syntheticPrototype' (default): intermediate prototype between the instance and
     *     `InputDeviceInfo.prototype`. Hides shims from `hasOwnProperty` on the instance, at
     *     the cost of a one-level prototype-chain depth difference.
     *   - 'instanceOwn': preserve `InputDeviceInfo.prototype` as the direct prototype; place
     *     own masked shims on the instance.
     * @returns {MediaDeviceInfo | InputDeviceInfo}
     */
    createMediaDeviceInfo(kind, shimMode = "syntheticPrototype") {
      const isInputDevice = kind === "videoinput" || kind === "audioinput";
      let deviceInfo;
      if (isInputDevice && typeof InputDeviceInfo !== "undefined" && InputDeviceInfo.prototype) {
        if (shimMode === "instanceOwn") {
          deviceInfo = Object.create(InputDeviceInfo.prototype);
          this.defineSyntheticGetCapabilities(deviceInfo);
        } else {
          const syntheticInputDeviceInfoPrototype = Object.create(InputDeviceInfo.prototype);
          this.defineSyntheticGetCapabilities(syntheticInputDeviceInfoPrototype);
          deviceInfo = Object.create(syntheticInputDeviceInfoPrototype);
        }
      } else {
        deviceInfo = Object.create(MediaDeviceInfo.prototype);
      }
      Object.defineProperties(deviceInfo, {
        deviceId: {
          value: "default",
          writable: false,
          configurable: false,
          enumerable: true
        },
        kind: {
          value: kind,
          writable: false,
          configurable: false,
          enumerable: true
        },
        label: {
          value: "",
          writable: false,
          configurable: false,
          enumerable: true
        },
        groupId: {
          value: "default-group",
          writable: false,
          configurable: false,
          enumerable: true
        },
        toJSON: {
          value: function() {
            return {
              deviceId: this.deviceId,
              kind: this.kind,
              label: this.label,
              groupId: this.groupId
            };
          },
          writable: false,
          configurable: false,
          enumerable: true
        }
      });
      return deviceInfo;
    }
    /**
     * Fallback device list when the deviceEnumeration messaging request fails.
     * Mimics pre-permission enumerateDevices (unlabeled devices) without calling native.
     * Includes audiooutput so sites can still detect speaker/output capability.
     * @param {'syntheticPrototype' | 'instanceOwn'} shimMode
     * @returns {MediaDeviceInfo[]}
     */
    createEnumerateDevicesFallback(shimMode) {
      return [
        this.createMediaDeviceInfo("videoinput", shimMode),
        this.createMediaDeviceInfo("audioinput", shimMode),
        this.createMediaDeviceInfo("audiooutput", shimMode)
      ];
    }
    /**
     * Helper to wrap a promise with timeout
     * @param {Promise} promise - Promise to wrap
     * @param {number} timeoutMs - Timeout in milliseconds
     * @returns {Promise} Promise that rejects on timeout
     */
    withTimeout(promise, timeoutMs) {
      const timeout = new Promise((_resolve, reject) => setTimeout(() => reject(new Error("Request timeout")), timeoutMs));
      return Promise.race([promise, timeout]);
    }
    /**
     * Fixes device enumeration to handle permission prompts gracefully
     */
    deviceEnumerationFix() {
      if (!window.MediaDevices) {
        return;
      }
      const enumerateDevicesProxy = new DDGProxy(this, MediaDevices.prototype, "enumerateDevices", {
        /**
         * @param {MediaDevices['enumerateDevices']} target
         * @param {MediaDevices} thisArg
         * @param {Parameters<MediaDevices['enumerateDevices']>} args
         * @returns {Promise<MediaDeviceInfo[]>}
         */
        apply: async (target, thisArg, args) => {
          const settings = this.getFeatureSetting("enumerateDevices") || {};
          const timeoutEnabled = settings.timeoutEnabled !== false;
          const timeoutMs = settings.timeoutMs ?? 2e3;
          const shimMode = settings.shimMode === "instanceOwn" ? "instanceOwn" : "syntheticPrototype";
          try {
            const messagingPromise = this.messaging.request(MSG_DEVICE_ENUMERATION, {});
            const response = timeoutEnabled ? await this.withTimeout(messagingPromise, timeoutMs) : await messagingPromise;
            if (response.willPrompt) {
              const devices = [];
              if (response.videoInput) {
                devices.push(this.createMediaDeviceInfo("videoinput", shimMode));
              }
              if (response.audioInput) {
                devices.push(this.createMediaDeviceInfo("audioinput", shimMode));
              }
              if (response.audioOutput) {
                devices.push(this.createMediaDeviceInfo("audiooutput", shimMode));
              }
              return Promise.resolve(devices);
            } else {
              return DDGReflect.apply(target, thisArg, args);
            }
          } catch (_err) {
            return Promise.resolve(this.createEnumerateDevicesFallback(shimMode));
          }
        }
      });
      enumerateDevicesProxy.overload();
    }
    /**
     * Fullscreen video for WebKit views that don't expose the Fullscreen API but can still play a
     * <video> fullscreen through `webkitEnterFullscreen()` (e.g. iOS WKWebView without
     * `isElementFullscreenEnabled`). Formerly the iOS `fullscreenvideo.js` user script.
     *
     * iOS only, and on by default there; `fullscreenVideo: 'disabled'` turns it off.
     *
     * `document.fullscreenEnabled` becomes true and `element.requestFullscreen()` plays the first
     * <video> in the element (piercing shadow roots) fullscreen. By default the rest of the API sites
     * use after detecting it is shimmed too: `requestFullscreen()` returns a promise,
     * `document.exitFullscreen()` and `document.fullscreenElement` exist, and `fullscreenchange`
     * fires when the native player opens and closes. Without these, sites that detect the API and
     * then call `exitFullscreen()` or `.then()` on the request throw.
     *
     * `fullscreenVideo: { state: 'enabled', fullApi: 'disabled' }` falls back to exactly what the
     * old iOS script did: no exit/element/events, and `requestFullscreen()` returns a boolean.
     *
     * Does nothing if the Fullscreen API is already exposed, or on the iPhone mobile user agent:
     * mobile YouTube doesn't exit fullscreen correctly when `requestFullscreen` is overridden
     * (https://github.com/brave/brave-ios/pull/2002), and iPhone Safari doesn't expose the API there.
     */
    fullscreenVideoFix() {
      try {
        const videoProto = (
          /** @type {WebKitVideoElement | undefined} */
          globalThis.HTMLVideoElement?.prototype
        );
        if (!videoProto || typeof videoProto.webkitEnterFullscreen !== "function") {
          return;
        }
        const doc = (
          /** @type {any} */
          document
        );
        if (doc.fullscreenEnabled || doc.webkitFullscreenEnabled) {
          return;
        }
        const userAgent = navigator.userAgent;
        if (/mobile/i.test(userAgent) && !/ipad/i.test(userAgent)) {
          return;
        }
        const fullApi = (this.getFeatureSetting("fullscreenVideo")?.fullApi ?? "enabled") === "enabled";
        const findVideo = (root) => {
          if (root instanceof HTMLVideoElement) return (
            /** @type {WebKitVideoElement} */
            root
          );
          const direct = root.querySelector("video");
          if (direct) return (
            /** @type {WebKitVideoElement} */
            direct
          );
          for (const element of root.querySelectorAll("*")) {
            if (element.shadowRoot) {
              const found = findVideo(element.shadowRoot);
              if (found) return found;
            }
          }
          return null;
        };
        this.defineProperty(document, "fullscreenEnabled", {
          get: () => true,
          configurable: true,
          enumerable: true
        });
        if (!fullApi) {
          this.defineProperty(HTMLElement.prototype, "requestFullscreen", {
            /** @this {HTMLElement} */
            value: function requestFullscreen() {
              const video = findVideo(this);
              if (!video) return false;
              video.webkitEnterFullscreen();
              return true;
            },
            writable: true,
            configurable: true,
            enumerable: true
          });
          return;
        }
        let fullscreenElement = null;
        let fullscreenVideo = null;
        const watchedVideos = /* @__PURE__ */ new WeakSet();
        const dispatchChange = (element) => {
          const event = new Event("fullscreenchange", { bubbles: true, composed: true });
          (element.isConnected ? element : document).dispatchEvent(event);
        };
        const watchVideo = (video) => {
          if (watchedVideos.has(video)) return;
          watchedVideos.add(video);
          video.addEventListener("webkitbeginfullscreen", () => {
            if (fullscreenVideo === video && fullscreenElement) {
              dispatchChange(fullscreenElement);
            }
          });
          video.addEventListener("webkitendfullscreen", () => {
            if (fullscreenVideo !== video || !fullscreenElement) return;
            const element = fullscreenElement;
            fullscreenElement = null;
            fullscreenVideo = null;
            dispatchChange(element);
          });
        };
        const enterFullscreen = (element) => {
          const video = findVideo(element);
          if (!video) {
            return Promise.reject(new TypeError("Fullscreen request denied"));
          }
          watchVideo(video);
          const previous = { element: fullscreenElement, video: fullscreenVideo };
          fullscreenElement = element;
          fullscreenVideo = video;
          try {
            video.webkitEnterFullscreen();
          } catch (e) {
            fullscreenElement = previous.element;
            fullscreenVideo = previous.video;
            return Promise.reject(e);
          }
          return Promise.resolve();
        };
        this.defineProperty(HTMLElement.prototype, "requestFullscreen", {
          /** @this {HTMLElement} */
          value: function requestFullscreen() {
            return enterFullscreen(this);
          },
          writable: true,
          configurable: true,
          enumerable: true
        });
        if (!("exitFullscreen" in Document.prototype)) {
          this.defineProperty(Document.prototype, "exitFullscreen", {
            value: function exitFullscreen() {
              const video = fullscreenVideo;
              if (!video) {
                return Promise.reject(new TypeError("Not in fullscreen"));
              }
              try {
                video.webkitExitFullscreen();
              } catch (e) {
                return Promise.reject(e);
              }
              return Promise.resolve();
            },
            writable: true,
            configurable: true,
            enumerable: true
          });
        }
        if (!("fullscreenElement" in Document.prototype)) {
          this.defineProperty(Document.prototype, "fullscreenElement", {
            get: () => fullscreenElement,
            configurable: true,
            enumerable: true
          });
        }
      } catch {
      }
    }
  };
  _activeShareRequest = new WeakMap();
  _activeScreenLockRequest = new WeakMap();
  _webNotifications = new WeakMap();
  _permissionPollingTimer = new WeakMap();
  var web_compat_default = WebCompat;

  // src/features/web-events.js
  var MSG_WEB_EVENT = "webEvent";
  var WebEvents = class extends ContentFeature {
    constructor() {
      super(...arguments);
      __publicField(this, "_exposedMethods", this._declareExposedMethods(["fireEvent"]));
    }
    init() {
    }
    /**
     * Forward a web event to the client via messaging.
     *
     * Other features (e.g. webDetection) call this via:
     * ```js
     * this.callFeatureMethod('webEvents', 'fireEvent', { type: 'adwall' });
     * ```
     *
     * @param {{ type: string, data?: Record<string, unknown> }} event
     */
    fireEvent({ type, data = {} }) {
      this.messaging.notify(MSG_WEB_EVENT, { type, data });
    }
  };
  var web_events_default = WebEvents;

  // src/detectors/utils/detection-utils.js
  function checkSelectors(selectors) {
    if (!selectors || !Array.isArray(selectors)) {
      return false;
    }
    return selectors.some((selector) => document.querySelector(selector));
  }
  function checkSelectorsWithVisibility(selectors) {
    if (!selectors || !Array.isArray(selectors)) {
      return false;
    }
    return selectors.some((selector) => {
      const element = document.querySelector(selector);
      return element && isVisible2(element);
    });
  }
  function checkWindowProperties(properties) {
    if (!properties || !Array.isArray(properties)) {
      return false;
    }
    return properties.some((prop) => prop in window);
  }
  function isVisible2(element) {
    const computedStyle = getComputedStyle(element);
    const rect = element.getBoundingClientRect();
    return rect.width > 0.5 && rect.height > 0.5 && computedStyle.display !== "none" && computedStyle.visibility !== "hidden" && +computedStyle.opacity > 0.05;
  }
  function getTextContent(element, sources) {
    if (!sources || sources.length === 0) {
      return element.textContent || "";
    }
    return sources.map((source) => {
      const value = Reflect.get(element, source);
      return typeof value === "string" ? value : "";
    }).join(" ");
  }
  function matchesSelectors(selectors) {
    if (!selectors || !Array.isArray(selectors)) {
      return false;
    }
    const elements = queryAllSelectors(selectors);
    return elements.length > 0;
  }
  function matchesTextPatterns(element, patterns, sources) {
    if (!patterns || !Array.isArray(patterns)) {
      return false;
    }
    const text2 = getTextContent(element, sources);
    return patterns.some((pattern) => {
      try {
        const regex = new RegExp(pattern, "i");
        return regex.test(text2);
      } catch {
        return false;
      }
    });
  }
  function checkTextPatterns(patterns, sources) {
    if (!patterns || !Array.isArray(patterns)) {
      return false;
    }
    return matchesTextPatterns(document.body, patterns, sources);
  }
  function queryAllSelectors(selectors, root = document) {
    if (!selectors || !Array.isArray(selectors) || selectors.length === 0) {
      return [];
    }
    const elements = root.querySelectorAll(selectors.join(","));
    return Array.from(elements);
  }
  function toRegExpArray(patterns, flags = "i") {
    if (!patterns || !Array.isArray(patterns)) {
      return [];
    }
    return patterns.map((p) => {
      try {
        return new RegExp(p, flags);
      } catch {
        return null;
      }
    }).filter(
      /** @type {(r: RegExp | null) => r is RegExp} */
      (r) => r !== null
    );
  }

  // src/detectors/detections/bot-detection.js
  function runBotDetection(config = {}) {
    const results = Object.entries(config).filter(([_2, challengeConfig]) => challengeConfig?.state === "enabled").map(([challengeId, challengeConfig]) => {
      const detected = checkSelectors(challengeConfig.selectors) || checkWindowProperties(challengeConfig.windowProperties || []);
      if (!detected) {
        return null;
      }
      const challengeStatus = findStatus(challengeConfig.statusSelectors);
      return {
        detected: true,
        vendor: challengeConfig.vendor,
        challengeType: challengeId,
        challengeStatus
      };
    }).filter(Boolean);
    return {
      detected: results.length > 0,
      type: "botDetection",
      results
    };
  }
  function findStatus(statusSelectors) {
    if (!Array.isArray(statusSelectors)) {
      return null;
    }
    const match = statusSelectors.find((statusConfig) => {
      const { selectors, textPatterns, textSources } = statusConfig;
      return matchesSelectors(selectors) || matchesTextPatterns(document.body, textPatterns, textSources);
    });
    return match?.status ?? null;
  }

  // src/detectors/detections/fraud-detection.js
  function runFraudDetection(config = {}) {
    const results = Object.entries(config).filter(([_2, alertConfig]) => alertConfig?.state === "enabled").map(([alertId, alertConfig]) => {
      const detected = checkSelectorsWithVisibility(alertConfig.selectors) || checkTextPatterns(alertConfig.textPatterns, alertConfig.textSources);
      if (!detected) {
        return null;
      }
      return {
        detected: true,
        alertId,
        category: alertConfig.type
      };
    }).filter(Boolean);
    return {
      detected: results.length > 0,
      type: "fraudDetection",
      results
    };
  }

  // src/detectors/detections/youtube-ad-detection.js
  var noopLogger = { info: () => {
  }, warn: () => {
  }, error: () => {
  } };
  var YouTubeAdDetector = class {
    /**
     * @param {YouTubeDetectorConfig} config - Configuration from privacy-config (required)
     * @param {{info: Function, warn: Function, error: Function}} [logger] - Optional logger from ContentFeature
     * @param {(type: string, data?: Record<string, unknown>) => void} [onEvent] - Callback fired when a new detection occurs (may be async)
     */
    constructor(config, logger, onEvent) {
      this.log = logger || noopLogger;
      this.onEvent = onEvent || (() => {
      });
      this.config = {
        playerSelectors: config.playerSelectors,
        adClasses: config.adClasses,
        adTextPatterns: config.adTextPatterns,
        sweepIntervalMs: config.sweepIntervalMs,
        slowLoadThresholdMs: config.slowLoadThresholdMs,
        staticAdSelectors: config.staticAdSelectors,
        playabilityErrorSelectors: config.playabilityErrorSelectors,
        playabilityErrorPatterns: config.playabilityErrorPatterns,
        adBlockerDetectionSelectors: config.adBlockerDetectionSelectors,
        adBlockerDetectionPatterns: config.adBlockerDetectionPatterns,
        loginStateSelectors: config.loginStateSelectors,
        fireDetectionEvents: config.fireDetectionEvents
      };
      this.state = this.createInitialState();
      this.pollInterval = null;
      this.rerootInterval = null;
      this.startRetryTimeout = null;
      this.trackedVideoElement = null;
      this.lastLoggedVideoId = null;
      this.currentVideoId = null;
      this.videoLoadStartTime = null;
      this.bufferingStartTime = null;
      this.lastSweepTime = null;
      this.lastSeekTime = null;
      this.playerRoot = null;
      this.adTextPatterns = toRegExpArray(this.config.adTextPatterns);
      this.playabilityErrorPatterns = toRegExpArray(this.config.playabilityErrorPatterns);
      this.adBlockerDetectionPatterns = toRegExpArray(this.config.adBlockerDetectionPatterns);
      this.cachedAdSelector = this.config.adClasses && this.config.adClasses.length > 0 ? this.config.adClasses.map((cls) => "." + cls).join(",") : null;
    }
    // =========================================================================
    // State Management
    // =========================================================================
    createInitialState() {
      return {
        detections: {
          videoAd: { count: 0, showing: false },
          staticAd: { count: 0, showing: false },
          playabilityError: {
            count: 0,
            showing: false,
            /** @type {string|null} */
            lastMessage: null
          },
          adBlocker: { count: 0, showing: false }
        },
        buffering: {
          count: 0,
          /** @type {number[]} */
          durations: []
        },
        videoLoads: 0,
        /** @type {{state: string, isPremium: boolean, rawIndicators: Object}|null} */
        loginState: null,
        perfMetrics: {
          /** @type {number[]} */
          sweepDurations: [],
          /** @type {number[]} */
          adCheckDurations: [],
          sweepCount: 0,
          /** @type {number[]} */
          top5SweepDurations: [],
          /** @type {number[]} */
          top5AdCheckDurations: [],
          sweepsOver10ms: 0,
          sweepsOver50ms: 0
        }
      };
    }
    /**
     * Fire an event notification for native telemetry/action handling.
     * @param {'videoAd'|'staticAd'|'playabilityError'|'adBlocker'|'buffering'} type
     */
    fireDetectionEvent(type) {
      if (this.config.fireDetectionEvents?.[type]) {
        try {
          const result = (
            /** @type {any} */
            this.onEvent(`youtube_${type}`, {
              loginState: this.state.loginState?.state || "unknown"
            })
          );
          if (result && typeof result.catch === "function") {
            result.catch(() => {
            });
          }
        } catch {
        }
      }
    }
    /**
     * Report a detection event
     * @param {'videoAd'|'staticAd'|'playabilityError'|'adBlocker'} type
     * @param {Object} [details]
     * @returns {boolean} Whether detection was new
     */
    reportDetection(type, details = {}) {
      const typeState = this.state.detections[type];
      if (typeState.showing) {
        if (!details.message || typeState.lastMessage === details.message) {
          return false;
        }
      }
      this.log.info(`Detection: ${type}`, details.message || "");
      typeState.showing = true;
      typeState.count++;
      if (details.message && "lastMessage" in typeState) {
        typeState.lastMessage = details.message;
      }
      this.fireDetectionEvent(type);
      return true;
    }
    /**
     * Clear a detection state
     * @param {'videoAd'|'staticAd'|'playabilityError'|'adBlocker'} type
     */
    clearDetection(type) {
      const typeState = this.state.detections[type];
      if (!typeState.showing) return;
      typeState.showing = false;
      if ("lastMessage" in typeState) {
        typeState.lastMessage = null;
      }
    }
    // =========================================================================
    // Main Detection Loop
    // =========================================================================
    /**
     * Run one sweep of all detection checks
     * Called periodically by the poll interval
     */
    sweep() {
      const sweepStart = performance.now();
      this.lastSweepTime = sweepStart;
      const root = this.findPlayerRoot();
      if (!root) return;
      this.attachVideoListeners(root);
      const adCheckStart = performance.now();
      const hasVideoAd = this.checkForVideoAds(root);
      const adCheckDuration = performance.now() - adCheckStart;
      if (hasVideoAd && !this.state.detections.videoAd.showing) {
        this.reportDetection("videoAd");
      } else if (!hasVideoAd && this.state.detections.videoAd.showing) {
        this.clearDetection("videoAd");
      }
      const hasStaticAd = this.checkForStaticAds(root);
      if (hasStaticAd && !this.state.detections.staticAd.showing) {
        this.reportDetection("staticAd");
      } else if (!hasStaticAd && this.state.detections.staticAd.showing) {
        this.clearDetection("staticAd");
      }
      const playabilityError = this.checkForPlayabilityErrors();
      if (playabilityError && !this.state.detections.playabilityError.showing) {
        this.reportDetection("playabilityError", { message: playabilityError });
      } else if (!playabilityError && this.state.detections.playabilityError.showing) {
        this.clearDetection("playabilityError");
      }
      const adBlockerDetected = this.checkForAdBlockerModals();
      if (adBlockerDetected && !this.state.detections.adBlocker.showing) {
        this.reportDetection("adBlocker");
      } else if (!adBlockerDetected && this.state.detections.adBlocker.showing) {
        this.clearDetection("adBlocker");
      }
      this.trackSweepPerformance(sweepStart, adCheckDuration);
    }
    /**
     * Track sweep performance metrics
     * @param {number} sweepStart
     * @param {number} adCheckDuration
     */
    trackSweepPerformance(sweepStart, adCheckDuration) {
      const sweepDuration = performance.now() - sweepStart;
      const perf = this.state.perfMetrics;
      perf.sweepDurations.push(sweepDuration);
      perf.adCheckDurations.push(adCheckDuration);
      perf.sweepCount++;
      perf.top5SweepDurations.push(sweepDuration);
      perf.top5SweepDurations.sort((a2, b2) => b2 - a2);
      if (perf.top5SweepDurations.length > 5) perf.top5SweepDurations.pop();
      perf.top5AdCheckDurations.push(adCheckDuration);
      perf.top5AdCheckDurations.sort((a2, b2) => b2 - a2);
      if (perf.top5AdCheckDurations.length > 5) perf.top5AdCheckDurations.pop();
      if (sweepDuration > 10) perf.sweepsOver10ms++;
      if (sweepDuration > 50) perf.sweepsOver50ms++;
      if (perf.sweepDurations.length > 50) {
        perf.sweepDurations.shift();
        perf.adCheckDurations.shift();
      }
    }
    // =========================================================================
    // Detection Helpers
    // =========================================================================
    /**
     * Check if a node looks like an ad
     * @param {Node} node
     * @returns {boolean}
     */
    looksLikeAdNode(node) {
      if (!(node instanceof HTMLElement)) return false;
      const classList = node.classList;
      const adClasses = this.config.adClasses;
      if (classList && adClasses && adClasses.some((adClass) => classList.contains(adClass))) {
        return true;
      }
      const txt = (node.innerText || "") + " " + (node.getAttribute("aria-label") || "");
      const patterns = this.adTextPatterns;
      return patterns && patterns.some((pattern) => pattern.test(txt));
    }
    /**
     * Check for visible video ads in the player
     * @param {Element} root - Player root element
     * @returns {boolean}
     */
    checkForVideoAds(root) {
      if (!this.cachedAdSelector) {
        return false;
      }
      if (root.matches && root.matches(this.cachedAdSelector)) {
        this.log.info("Ad detected: root element matches ad selector");
        return true;
      }
      const adElements = root.querySelectorAll(this.cachedAdSelector);
      const hasAd = Array.from(adElements).some((el) => isVisible2(el) && this.looksLikeAdNode(el));
      if (hasAd) {
        this.log.info("Ad detected: child element matches ad selector");
      }
      return hasAd;
    }
    /**
     * Check for static overlay ads (image ads over the player)
     * @param {Element|null} [root] - Player root already resolved by the sweep, if any
     * @returns {boolean}
     */
    checkForStaticAds(root) {
      const selectors = this.config.staticAdSelectors;
      if (!selectors || !selectors.background) {
        return false;
      }
      const player = root ?? this.playerRoot ?? this.findPlayerRoot();
      if (!player || !/\bad-showing\b|\bad-interrupting\b/.test((player.className || "").toString())) {
        return false;
      }
      const background = document.querySelector(selectors.background);
      if (!background || !isVisible2(background)) {
        return false;
      }
      const thumbnail = document.querySelector(selectors.thumbnail);
      const image = document.querySelector(selectors.image);
      if (!thumbnail && !image) {
        return false;
      }
      const video = document.querySelector("#movie_player video, .html5-video-player video");
      const videoNotPlaying = !video || video.paused && video.currentTime < 1;
      if (image) {
        const img = image.querySelector("img");
        if (img && img.src && isVisible2(image)) {
          return true;
        }
      }
      if (thumbnail && isVisible2(thumbnail) && videoNotPlaying) {
        return true;
      }
      return false;
    }
    /**
     * Check for visible elements matching selectors and text patterns
     * @param {string[]} selectors
     * @param {RegExp[]} patterns
     * @param {Object} [options]
     * @returns {string|null} Matched text or null
     */
    checkVisiblePatternMatch(selectors, patterns, options = {}) {
      if (!selectors || !selectors.length || !patterns || !patterns.length) {
        return null;
      }
      const maxLen = options.maxLength || 100;
      const checkAttributedStrings = options.checkAttributedStrings || false;
      const checkDialogFallback = options.checkDialogFallback || false;
      for (const selector of selectors) {
        const el = (
          /** @type {HTMLElement | null} */
          document.querySelector(selector)
        );
        if (el && isVisible2(el)) {
          const text2 = el.innerText || el.textContent || "";
          for (const pattern of patterns) {
            if (pattern.test(text2)) {
              return text2.trim().substring(0, maxLen);
            }
          }
          if (checkAttributedStrings) {
            const attributedStrings = el.querySelectorAll('.yt-core-attributed-string[role="text"]');
            for (const attrEl of attributedStrings) {
              const attrText = attrEl.textContent || "";
              for (const pattern of patterns) {
                if (pattern.test(attrText)) {
                  return attrText.trim().substring(0, maxLen);
                }
              }
            }
          }
        }
      }
      if (checkDialogFallback) {
        const bodyText = document.body?.innerText || "";
        for (const pattern of patterns) {
          if (pattern.test(bodyText)) {
            const dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], .ytd-popup-container');
            for (const dialog of dialogs) {
              if (dialog instanceof HTMLElement && isVisible2(dialog)) {
                const dialogText = dialog.innerText || "";
                if (pattern.test(dialogText)) {
                  return dialogText.trim().substring(0, maxLen);
                }
              }
            }
          }
        }
      }
      return null;
    }
    /**
     * Check for playability errors (bot detection, content blocking)
     * @returns {string|null}
     */
    checkForPlayabilityErrors() {
      if (!this.isVideoWatchContext()) {
        return null;
      }
      return this.checkVisiblePatternMatch(this.config.playabilityErrorSelectors, this.playabilityErrorPatterns, {
        maxLength: 100,
        checkAttributedStrings: true
      });
    }
    /**
     * Check for ad blocker detection modals
     * @returns {string|null}
     */
    checkForAdBlockerModals() {
      return this.checkVisiblePatternMatch(this.config.adBlockerDetectionSelectors, this.adBlockerDetectionPatterns, {
        maxLength: 150,
        checkDialogFallback: true
      });
    }
    // =========================================================================
    // DOM Queries
    // =========================================================================
    /**
     * Find the YouTube player root element
     * @returns {Element|null}
     */
    findPlayerRoot() {
      if (!this.config.playerSelectors || !this.config.playerSelectors.length) {
        return null;
      }
      for (const selector of this.config.playerSelectors) {
        const el = document.querySelector(selector);
        if (el) return el;
      }
      return null;
    }
    /**
     * Get current video ID from URL
     * @returns {string|null}
     */
    getVideoId() {
      const urlParams = new URLSearchParams(window.location.search);
      return urlParams.get("v");
    }
    /**
     * Whether the current page is an actual video-watch surface — a standard watch page
     * (`?v=<id>`) or a Shorts/live/embed path. Used to avoid firing playability-error
     * detections on non-playback pages (channel/home), where a featured-preview player
     * can transiently show an unavailability message for a video the user isn't watching.
     * @returns {boolean}
     */
    isVideoWatchContext() {
      const pathname = window.location.pathname;
      return !!this.getVideoId() || pathname === "/watch" || /^\/(shorts|live|embed)\//.test(pathname);
    }
    // =========================================================================
    // Login State Detection
    // =========================================================================
    /**
     * Detect YouTube user login state using DOM elements
     * @returns {{state: string, isPremium: boolean, rawIndicators: Object}}
     */
    detectLoginState() {
      const selectors = this.config.loginStateSelectors;
      if (!selectors) {
        return { state: "unknown", isPremium: false, rawIndicators: {} };
      }
      const indicators = {
        hasSignInButton: false,
        hasAvatarButton: false,
        hasPremiumLogo: false
      };
      try {
        indicators.hasSignInButton = !!document.querySelector(selectors.signInButton);
        indicators.hasAvatarButton = !!document.querySelector(selectors.avatarButton);
        indicators.hasPremiumLogo = !!document.querySelector(selectors.premiumLogo);
      } catch {
      }
      let loginState = "unknown";
      if (indicators.hasPremiumLogo) {
        loginState = "premium";
      } else if (indicators.hasAvatarButton) {
        loginState = "logged-in";
      } else if (indicators.hasSignInButton) {
        loginState = "logged-out";
      }
      return {
        state: loginState,
        isPremium: indicators.hasPremiumLogo,
        rawIndicators: indicators
      };
    }
    /**
     * Detect login state with retries for timing issues
     * @param {number} [attempt=1]
     */
    detectAndLogLoginState(attempt = 1) {
      if (this.state.loginState?.state && this.state.loginState.state !== "unknown") {
        return;
      }
      const loginState = this.detectLoginState();
      if (loginState.state !== "unknown" || attempt >= 5) {
        this.state.loginState = loginState;
      } else {
        const delay = attempt * 500;
        setTimeout(() => this.detectAndLogLoginState(attempt + 1), delay);
      }
    }
    // =========================================================================
    // Video Tracking
    // =========================================================================
    /**
     * Attach event listeners to video element for tracking
     * @param {Element} root - Player root element
     * @param {number} [attempt=1] - Current retry attempt
     */
    attachVideoListeners(root, attempt = 1) {
      const videoElement = (
        /** @type {HTMLVideoElement | null} */
        root?.querySelector("video")
      );
      if (!videoElement) {
        if (attempt < 25) {
          setTimeout(() => this.attachVideoListeners(root, attempt + 1), 500);
        }
        return;
      }
      if (this.trackedVideoElement === videoElement) return;
      this.trackedVideoElement = videoElement;
      const onLoadStart = () => {
        const vid2 = this.getVideoId();
        if (vid2 && vid2 !== this.lastLoggedVideoId) {
          this.lastLoggedVideoId = vid2;
          this.currentVideoId = vid2;
          this.videoLoadStartTime = performance.now();
          this.state.videoLoads++;
        }
      };
      const onPlaying = () => {
        let firedBufferingEvent = false;
        if (this.bufferingStartTime) {
          const bufferingDuration = performance.now() - this.bufferingStartTime;
          this.state.buffering.durations.push(Math.round(bufferingDuration));
          if (this.state.buffering.durations.length > 50) {
            this.state.buffering.durations.shift();
          }
          if (bufferingDuration > this.config.slowLoadThresholdMs) {
            this.fireDetectionEvent("buffering");
            firedBufferingEvent = true;
          }
          this.bufferingStartTime = null;
        }
        if (!this.videoLoadStartTime) return;
        const loadTime = performance.now() - this.videoLoadStartTime;
        const isSlow = loadTime > this.config.slowLoadThresholdMs;
        const duringAd = this.state.detections.videoAd.showing;
        const tabWasHidden = document.hidden;
        const tooLong = loadTime > 3e4;
        if (isSlow && !duringAd && !tabWasHidden && !tooLong) {
          this.state.buffering.count++;
          this.state.buffering.durations.push(Math.round(loadTime));
          if (!firedBufferingEvent) {
            this.fireDetectionEvent("buffering");
          }
          if (this.state.buffering.durations.length > 50) {
            this.state.buffering.durations.shift();
          }
        }
        this.videoLoadStartTime = null;
      };
      const onWaiting = () => {
        if (this.state.detections.videoAd.showing) return;
        if (videoElement.currentTime < 0.5) return;
        const recentlySeekd = this.lastSeekTime && performance.now() - this.lastSeekTime < 3e3;
        if (videoElement.seeking || recentlySeekd) return;
        if (!this.bufferingStartTime) {
          this.bufferingStartTime = performance.now();
          this.state.buffering.count++;
        }
      };
      const onSeeking = () => {
        this.lastSeekTime = performance.now();
      };
      videoElement.addEventListener("loadstart", onLoadStart);
      videoElement.addEventListener("playing", onPlaying);
      videoElement.addEventListener("waiting", onWaiting);
      videoElement.addEventListener("seeking", onSeeking);
      const vid = this.getVideoId();
      if (vid && vid !== this.lastLoggedVideoId) {
        this.lastLoggedVideoId = vid;
        this.currentVideoId = vid;
        this.state.videoLoads++;
      }
    }
    // =========================================================================
    // SPA Navigation
    // =========================================================================
    // =========================================================================
    // Lifecycle
    // =========================================================================
    /**
     * Start the detector
     * @param {number} [attempt=1] - Current retry attempt
     */
    start(attempt = 1) {
      this.log.info("YouTubeAdDetector starting...");
      const root = this.findPlayerRoot();
      if (!root) {
        if (attempt < 25) {
          this.log.info(`Player root not found, retrying in 500ms (attempt ${attempt}/25)`);
          this.startRetryTimeout = setTimeout(() => this.start(attempt + 1), 500);
        } else {
          this.log.info("Player root not found after 25 attempts, giving up");
        }
        return;
      }
      this.playerRoot = root;
      this.log.info("Player root found:", root.id || root.className);
      this.detectAndLogLoginState();
      this.attachVideoListeners(root);
      this.sweep();
      this.pollInterval = setInterval(() => this.sweep(), this.config.sweepIntervalMs || 2e3);
      this.log.info(`Detector started, sweep interval: ${this.config.sweepIntervalMs}ms`);
      this.rerootInterval = setInterval(() => {
        const r = this.findPlayerRoot();
        if (r && r !== this.playerRoot) {
          this.playerRoot = r;
          if (this.pollInterval) clearInterval(this.pollInterval);
          this.pollInterval = setInterval(() => this.sweep(), this.config.sweepIntervalMs || 2e3);
        }
      }, 1e3);
    }
    /**
     * Stop the detector
     */
    stop() {
      if (this.startRetryTimeout) {
        clearTimeout(this.startRetryTimeout);
        this.startRetryTimeout = null;
      }
      if (this.pollInterval) {
        clearInterval(this.pollInterval);
        this.pollInterval = null;
      }
      if (this.rerootInterval) {
        clearInterval(this.rerootInterval);
        this.rerootInterval = null;
      }
    }
    // =========================================================================
    // Results
    // =========================================================================
    /**
     * Get detection results in standard format
     * @returns {Object}
     */
    getResults() {
      const d = this.state.detections;
      const totalBufferingMs = this.state.buffering.durations.reduce((sum, dur) => sum + dur, 0);
      const avgBufferingMs = this.state.buffering.durations.length > 0 ? totalBufferingMs / this.state.buffering.durations.length : 0;
      const bufferAvgSec = Math.round(avgBufferingMs / 1e3);
      let loginState = this.state.loginState;
      if (!loginState || loginState.state === "unknown") {
        const freshCheck = this.detectLoginState();
        if (freshCheck.state !== "unknown") {
          this.state.loginState = freshCheck;
          loginState = freshCheck;
        }
      }
      const perf = this.state.perfMetrics;
      let sweepAvgMs = null;
      if (perf && perf.sweepCount > 0 && perf.sweepDurations.length > 0) {
        const avg = perf.sweepDurations.reduce((a2, b2) => a2 + b2, 0) / perf.sweepDurations.length;
        sweepAvgMs = Math.round(avg);
      }
      return {
        detected: d.videoAd.count > 0 || d.staticAd.count > 0 || d.playabilityError.count > 0 || d.adBlocker.count > 0 || this.state.buffering.count > 0,
        type: "youtubeAds",
        results: [
          {
            adsDetected: d.videoAd.count,
            staticAdsDetected: d.staticAd.count,
            playabilityErrorsDetected: d.playabilityError.count,
            adBlockerDetectionCount: d.adBlocker.count,
            bufferingCount: this.state.buffering.count,
            bufferAvgSec,
            userState: loginState?.state || "unknown",
            sweepAvgMs
          }
        ]
      };
    }
  };
  var detectorInstance = null;
  function runYoutubeAdDetection(config, logger, fireEvent) {
    const hostname = window.location.hostname;
    const isYouTube = hostname === "youtube.com" || hostname.endsWith(".youtube.com");
    const isTestDomain = hostname === "privacy-test-pages.site" || hostname.endsWith(".privacy-test-pages.site") || hostname === "localhost";
    if (!isYouTube && !isTestDomain) {
      return { detected: false, type: "youtubeAds", results: [] };
    }
    if (config?.state !== "enabled" && config?.state !== "internal") {
      return { detected: false, type: "youtubeAds", results: [] };
    }
    if (detectorInstance) {
      if (fireEvent) {
        detectorInstance.onEvent = fireEvent;
      }
      return detectorInstance.getResults();
    }
    if (!config) {
      return { detected: false, type: "youtubeAds", results: [] };
    }
    detectorInstance = new YouTubeAdDetector(config, logger, fireEvent);
    detectorInstance.start();
    return detectorInstance.getResults();
  }

  // src/features/web-interference-detection.js
  var WebInterferenceDetection = class extends ContentFeature {
    init() {
      const settings = this.getFeatureSetting("interferenceTypes");
      const fireEvent = async (type, data) => {
        try {
          const result = await this.callFeatureMethod("webEvents", "fireEvent", { type, data });
          if (result instanceof CallFeatureMethodError && this.isDebug) {
            this.log.warn("webEvents.fireEvent failed:", result.message);
          }
        } catch {
        }
      };
      runYoutubeAdDetection(settings?.youtubeAds, this.log, fireEvent);
      this.messaging.subscribe("detectInterference", (params) => {
        const { types = [] } = (
          /** @type {DetectInterferenceParams} */
          params ?? {}
        );
        const results = {};
        if (types.includes("botDetection")) {
          results.botDetection = runBotDetection(settings?.botDetection);
        }
        if (types.includes("fraudDetection")) {
          results.fraudDetection = runFraudDetection(settings?.fraudDetection);
        }
        return results;
      });
    }
  };

  // src/features/breakage-reporting/utils.js
  function getJsPerformanceMetrics() {
    const paintResources = performance.getEntriesByType("paint");
    const firstPaint = paintResources.find((entry) => entry.name === "first-contentful-paint");
    return firstPaint ? [firstPaint.startTime] : [];
  }
  function returnError(errorMessage) {
    return { error: errorMessage, success: false };
  }
  function waitForLCP(timeoutMs = 500) {
    return new Promise((resolve) => {
      const refs = {};
      const cleanup = () => {
        if (refs.obs) refs.obs.disconnect();
        if (refs.id) clearTimeout(refs.id);
      };
      refs.id = setTimeout(() => {
        cleanup();
        resolve(null);
      }, timeoutMs);
      refs.obs = new PerformanceObserver((list) => {
        const entries = list.getEntries();
        const lastEntry = entries[entries.length - 1];
        if (lastEntry) {
          cleanup();
          resolve(lastEntry.startTime);
        }
      });
      try {
        refs.obs.observe({ type: "largest-contentful-paint", buffered: true });
      } catch (error) {
        cleanup();
        resolve(null);
      }
    });
  }
  async function getExpandedPerformanceMetrics(timeoutMs = 500) {
    try {
      if (document.readyState !== "complete") {
        return returnError("Document not ready");
      }
      const navigation = (
        /** @type {PerformanceNavigationTiming} */
        performance.getEntriesByType("navigation")[0]
      );
      const paint = performance.getEntriesByType("paint");
      const resources = (
        /** @type {PerformanceResourceTiming[]} */
        performance.getEntriesByType("resource")
      );
      const fcp = paint.find((p) => p.name === "first-contentful-paint");
      let largestContentfulPaint = null;
      if (PerformanceObserver.supportedEntryTypes.includes("largest-contentful-paint")) {
        largestContentfulPaint = await waitForLCP(timeoutMs);
      }
      const totalResourceSize = resources.reduce((sum, r) => sum + (r.transferSize || 0), 0);
      if (navigation) {
        return {
          success: true,
          metrics: {
            // Core timing metrics (in milliseconds)
            loadComplete: navigation.loadEventEnd - navigation.fetchStart,
            domComplete: navigation.domComplete - navigation.fetchStart,
            domContentLoaded: navigation.domContentLoadedEventEnd - navigation.fetchStart,
            domInteractive: navigation.domInteractive - navigation.fetchStart,
            // Paint metrics
            firstContentfulPaint: fcp ? fcp.startTime : null,
            largestContentfulPaint,
            // Network metrics
            timeToFirstByte: navigation.responseStart - navigation.fetchStart,
            responseTime: navigation.responseEnd - navigation.responseStart,
            serverTime: navigation.responseStart - navigation.requestStart,
            // Size metrics (in octets)
            transferSize: navigation.transferSize,
            encodedBodySize: navigation.encodedBodySize,
            decodedBodySize: navigation.decodedBodySize,
            // Resource metrics
            resourceCount: resources.length,
            totalResourcesSize: totalResourceSize,
            // Additional metadata
            protocol: navigation.nextHopProtocol,
            redirectCount: navigation.redirectCount,
            navigationType: navigation.type
          }
        };
      }
      return returnError("No navigation timing found");
    } catch (e) {
      const message = e instanceof Error ? e.message : String(e);
      return returnError("JavaScript execution error: " + message);
    }
  }

  // src/features/breakage-reporting.js
  var BreakageReporting = class extends ContentFeature {
    init() {
      const isExpandedPerformanceMetricsEnabled = this.getFeatureSettingEnabled("expandedPerformanceMetrics", "enabled");
      this.messaging.subscribe("getBreakageReportValues", async () => {
        const breakageDataPayload = (
          /** @type {Record<string, unknown>} */
          {}
        );
        const jsPerformance = getJsPerformanceMetrics();
        const referrer = document.referrer;
        const result = {
          jsPerformance,
          referrer
        };
        const getOpener = this.getFeatureSettingEnabled("opener", "enabled");
        if (getOpener) {
          result.opener = !!window.opener;
        }
        const getReloaded = this.getFeatureSettingEnabled("reloaded", "enabled");
        if (getReloaded) {
          result.pageReloaded = window.performance.navigation && window.performance.navigation.type === 1 || /** @type {PerformanceNavigationTiming[]} */
          window.performance.getEntriesByType("navigation").map((nav) => nav.type).includes("reload");
        }
        try {
          await this.callFeatureMethod("webDetection", "runDetectors", { trigger: "breakageReport" });
        } catch {
        }
        try {
          const webDetectionResults = await this.callFeatureMethod("webDetection", "getBreakageReportData");
          if (!(webDetectionResults instanceof CallFeatureMethodError) && webDetectionResults.length > 0) {
            breakageDataPayload.webDetection = webDetectionResults;
          }
        } catch {
        }
        const detectorSettings = this.getFeatureSetting("interferenceTypes", "webInterferenceDetection");
        if (detectorSettings) {
          result.detectorData = {
            botDetection: runBotDetection(detectorSettings.botDetection),
            fraudDetection: runFraudDetection(detectorSettings.fraudDetection),
            // youtubeAds is intentionally not timed: the YouTube detector is
            // excluded from detectorPerf and keeps its own internal metrics.
            youtubeAds: runYoutubeAdDetection(detectorSettings.youtubeAds)
          };
        }
        if (isExpandedPerformanceMetricsEnabled) {
          const expandedPerformanceMetrics = await getExpandedPerformanceMetrics();
          if (expandedPerformanceMetrics.success) {
            result.expandedPerformanceMetrics = expandedPerformanceMetrics.metrics;
          }
        }
        if (result.detectorData) {
          breakageDataPayload.detectorData = result.detectorData;
        }
        const detectorPerfStats = await this.callFeatureMethod("detectorPerf", "getBreakageReportStats");
        if (!(detectorPerfStats instanceof CallFeatureMethodError) && detectorPerfStats != null) {
          breakageDataPayload.detectorPerf = detectorPerfStats;
        }
        if (Object.keys(breakageDataPayload).length > 0) {
          try {
            result.breakageData = encodeURIComponent(JSON.stringify(breakageDataPayload));
          } catch (e) {
            result.breakageData = encodeURIComponent(JSON.stringify({ error: "encoding_failed" }));
          }
        }
        this.messaging.notify("breakageReportResult", result);
      });
    }
  };

  // src/features/duckplayer/constants.js
  var MSG_NAME_INITIAL_SETUP = "initialSetup";
  var MSG_NAME_SET_VALUES = "setUserValues";
  var MSG_NAME_READ_VALUES = "getUserValues";
  var MSG_NAME_READ_VALUES_SERP = "readUserValues";
  var MSG_NAME_OPEN_PLAYER = "openDuckPlayer";
  var MSG_NAME_OPEN_INFO = "openInfo";
  var MSG_NAME_PUSH_DATA = "onUserValuesChanged";
  var MSG_NAME_PIXEL = "sendDuckPlayerPixel";
  var MSG_NAME_PROXY_INCOMING = "ddg-serp-yt";
  var MSG_NAME_PROXY_RESPONSE = "ddg-serp-yt-response";

  // src/features/duckplayer/overlay-messages.js
  var DuckPlayerOverlayMessages = class {
    /**
     * @param {Messaging} messaging
     * @param {import('./environment.js').Environment} environment
     * @internal
     */
    constructor(messaging, environment) {
      this.messaging = messaging;
      this.environment = environment;
    }
    /**
     * @returns {Promise<import("../duck-player.js").OverlaysInitialSettings>}
     */
    initialSetup() {
      if (this.environment.isIntegrationMode()) {
        return Promise.resolve({
          userValues: {
            overlayInteracted: false,
            privatePlayerMode: { alwaysAsk: {} }
          },
          ui: {}
        });
      }
      return this.messaging.request(MSG_NAME_INITIAL_SETUP);
    }
    /**
     * Inform the native layer that an interaction occurred
     * @param {import("../duck-player.js").UserValues} userValues
     * @returns {Promise<import("../duck-player.js").UserValues>}
     */
    setUserValues(userValues) {
      return this.messaging.request(MSG_NAME_SET_VALUES, userValues);
    }
    /**
     * @returns {Promise<import("../duck-player.js").UserValues>}
     */
    getUserValues() {
      return this.messaging.request(MSG_NAME_READ_VALUES, {});
    }
    /**
     * @param {Pixel} pixel
     */
    sendPixel(pixel) {
      this.messaging.notify(MSG_NAME_PIXEL, {
        pixelName: pixel.name(),
        params: pixel.params()
      });
    }
    /**
     * This is sent when the user wants to open Duck Player.
     * See {@link OpenInDuckPlayerMsg} for params
     * @param {OpenInDuckPlayerMsg} params
     */
    openDuckPlayer(params) {
      return this.messaging.notify(MSG_NAME_OPEN_PLAYER, params);
    }
    /**
     * This is sent when the user wants to open Duck Player.
     */
    openInfo() {
      return this.messaging.notify(MSG_NAME_OPEN_INFO);
    }
    /**
     * Get notification when preferences/state changed
     * @param {(userValues: import("../duck-player.js").UserValues) => void} cb
     */
    onUserValuesChanged(cb) {
      return this.messaging.subscribe("onUserValuesChanged", (value) => {
        cb(
          /** @type {import("../duck-player.js").UserValues} */
          value
        );
      });
    }
    /**
     * Get notification when ui settings changed
     * @param {(userValues: import("../duck-player.js").UISettings) => void} cb
     */
    onUIValuesChanged(cb) {
      return this.messaging.subscribe("onUIValuesChanged", (value) => {
        cb(
          /** @type {import("../duck-player.js").UISettings} */
          value
        );
      });
    }
    /**
     * This allows our SERP to interact with Duck Player settings.
     */
    serpProxy() {
      function respond(kind, data) {
        window.dispatchEvent(
          new CustomEvent(MSG_NAME_PROXY_RESPONSE, {
            detail: { kind, data },
            composed: true,
            bubbles: true
          })
        );
      }
      this.onUserValuesChanged((values) => {
        respond(MSG_NAME_PUSH_DATA, values);
      });
      window.addEventListener(MSG_NAME_PROXY_INCOMING, (evt) => {
        try {
          assertCustomEvent(evt);
          if (evt.detail.kind === MSG_NAME_SET_VALUES) {
            return this.setUserValues(
              /** @type {import("../duck-player.js").UserValues} */
              evt.detail.data
            ).then((updated) => respond(MSG_NAME_PUSH_DATA, updated)).catch(console.error);
          }
          if (evt.detail.kind === MSG_NAME_READ_VALUES_SERP) {
            return this.getUserValues().then((updated) => respond(MSG_NAME_PUSH_DATA, updated)).catch(console.error);
          }
          if (evt.detail.kind === MSG_NAME_OPEN_INFO) {
            return this.openInfo();
          }
          console.warn("unhandled event", evt);
        } catch (e) {
          console.warn("cannot handle this message", e);
        }
      });
    }
  };
  function assertCustomEvent(event) {
    if (!("detail" in event)) throw new Error("none-custom event");
    const detail = (
      /** @type {{kind: unknown}} */
      event.detail
    );
    if (typeof detail.kind !== "string") throw new Error("custom event requires detail.kind to be a string");
  }
  function holdDurationBucket(elapsedMs) {
    const seconds = elapsedMs / 1e3;
    if (seconds < 1) return "0-1";
    if (seconds < 5) return "1-5";
    if (seconds < 10) return "5-10";
    if (seconds < 30) return "10-30";
    return "30+";
  }
  var Pixel = class {
    /**
     * A list of known pixels
     * @param {{name: "overlay"}
     *   | {name: "play.use", remember: "0" | "1"}
     *   | {name: "play.use.thumbnail"}
     *   | {name: "play.do_not_use", remember: "0" | "1"}
     *   | {name: "play.do_not_use.dismiss"}
     *   | {name: "buffering.hold_removed", reason: import('./buffering-hold.js').HoldRemovalReason, elapsedMs: number, timedOut: boolean}} input
     */
    constructor(input) {
      this.input = input;
    }
    name() {
      return this.input.name;
    }
    params() {
      switch (this.input.name) {
        case "overlay":
          return {};
        case "play.use.thumbnail":
          return {};
        case "play.use":
        case "play.do_not_use": {
          return { remember: this.input.remember };
        }
        case "play.do_not_use.dismiss":
          return {};
        case "buffering.hold_removed":
          return {
            reason: this.input.reason,
            duration: holdDurationBucket(this.input.elapsedMs),
            timed_out: this.input.timedOut ? "1" : "0"
          };
        default:
          throw new Error("unreachable");
      }
    }
  };
  var OpenInDuckPlayerMsg = class {
    /**
     * @param {object} params
     * @param {string} params.href
     */
    constructor(params) {
      this.href = params.href;
    }
  };

  // src/features/duckplayer/util.js
  var SideEffects = class {
    /**
     * @param {object} params
     * @param {boolean} [params.debug]
     */
    constructor({ debug: debug2 = false } = {}) {
      /** @type {{fn: () => void, name: string}[]} */
      __publicField(this, "_cleanups", []);
      this.debug = debug2;
    }
    /**
     * Wrap a side-effecting operation for easier debugging
     * and teardown/release of resources
     * @param {string} name
     * @param {() => () => void} fn
     */
    add(name, fn) {
      try {
        if (this.debug) {
          console.log("\u2622\uFE0F", name);
        }
        const cleanup = fn();
        if (typeof cleanup === "function") {
          this._cleanups.push({ name, fn: cleanup });
        }
      } catch (e) {
        console.error("%s threw an error", name, e);
      }
    }
    /**
     * Remove elements, event listeners etc
     * @param {string} [name]
     */
    destroy(name) {
      const cleanups = name ? this._cleanups.filter((c) => c.name === name) : this._cleanups;
      for (const cleanup of cleanups) {
        if (typeof cleanup.fn === "function") {
          try {
            if (this.debug) {
              console.log("\u{1F5D1}\uFE0F", cleanup.name);
            }
            cleanup.fn();
          } catch (e) {
            console.error(`cleanup ${cleanup.name} threw`, e);
          }
        } else {
          throw new Error("invalid cleanup");
        }
      }
      if (name) {
        this._cleanups = this._cleanups.filter((c) => c.name !== name);
      } else {
        this._cleanups = [];
      }
    }
  };
  var _VideoParams = class _VideoParams {
    /**
     * @param {string} id - the YouTube video ID
     * @param {string|null|undefined} time - an optional time
     */
    constructor(id, time) {
      this.id = id;
      this.time = time;
    }
    /**
     * @returns {string}
     */
    toPrivatePlayerUrl() {
      const duckUrl = new URL(`duck://player/${this.id}`);
      if (this.time) {
        duckUrl.searchParams.set("t", this.time);
      }
      return duckUrl.href;
    }
    /**
     * Get the large thumbnail URL for the current video id
     *
     * @returns {string}
     */
    toLargeThumbnailUrl() {
      const url = new URL(`/vi/${this.id}/maxresdefault.jpg`, "https://i.ytimg.com");
      return url.href;
    }
    /**
     * Create a VideoParams instance from a href, only if it's on the watch page
     *
     * @param {string} href
     * @returns {VideoParams|null}
     */
    static forWatchPage(href) {
      let url;
      try {
        url = new URL(href);
      } catch (e) {
        return null;
      }
      if (!url.pathname.startsWith("/watch")) {
        return null;
      }
      return _VideoParams.fromHref(url.href);
    }
    /**
     * Convert a relative pathname into VideoParams
     *
     * @param {string} pathname
     * @returns {VideoParams|null}
     */
    static fromPathname(pathname) {
      let url;
      try {
        url = new URL(pathname, window.location.origin);
      } catch (e) {
        return null;
      }
      return _VideoParams.fromHref(url.href);
    }
    /**
     * Convert a href into valid video params. Those can then be converted into a private player
     * link when needed
     *
     * @param {string} href
     * @returns {VideoParams|null}
     */
    static fromHref(href) {
      let url;
      try {
        url = new URL(href);
      } catch (e) {
        return null;
      }
      let id = null;
      const vParam = url.searchParams.get("v");
      const tParam = url.searchParams.get("t");
      let time = null;
      if (vParam && _VideoParams.validVideoId.test(vParam)) {
        id = vParam;
      } else {
        return null;
      }
      if (tParam && _VideoParams.validTimestamp.test(tParam)) {
        time = tParam;
      }
      return new _VideoParams(id, time);
    }
  };
  __publicField(_VideoParams, "validVideoId", /^[a-zA-Z0-9-_]+$/);
  __publicField(_VideoParams, "validTimestamp", /^[0-9hms]+$/);
  var VideoParams = _VideoParams;
  var DomState = class {
    constructor() {
      __publicField(this, "loaded", false);
      /** @type {Array<() => void>} */
      __publicField(this, "loadedCallbacks", []);
      window.addEventListener("DOMContentLoaded", () => {
        this.loaded = true;
        this.loadedCallbacks.forEach((cb) => cb());
      });
    }
    /**
     * @param {() => void} loadedCallback
     */
    onLoaded(loadedCallback) {
      if (this.loaded) return loadedCallback();
      this.loadedCallbacks.push(loadedCallback);
    }
  };

  // src/features/duckplayer/assets/styles.css
  var styles_default = '/* -- THUMBNAIL OVERLAY -- */\n.ddg-overlay {\n    font-family: system, -apple-system, system-ui, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif, "Apple Color Emoji", "Segoe UI Emoji", "Segoe UI Symbol";\n    position: absolute;\n    margin-top: 5px;\n    margin-left: 5px;\n    z-index: 1000;\n    height: 32px;\n\n    background: rgba(0, 0, 0, 0.6);\n    box-shadow: 0px 1px 2px rgba(0, 0, 0, 0.25), 0px 4px 8px rgba(0, 0, 0, 0.1), inset 0px 0px 0px 1px rgba(0, 0, 0, 0.18);\n    backdrop-filter: blur(2px);\n    -webkit-backdrop-filter: blur(2px);\n    border-radius: 6px;\n\n    transition: 0.15s linear background;\n}\n\n.ddg-overlay a.ddg-play-privately {\n    color: white;\n    text-decoration: none;\n    font-style: normal;\n    font-weight: 600;\n    font-size: 12px;\n}\n\n.ddg-overlay .ddg-dax,\n.ddg-overlay .ddg-play-icon {\n    display: inline-block;\n\n}\n\n.ddg-overlay .ddg-dax {\n    float: left;\n    padding: 4px 4px;\n    width: 24px;\n    height: 24px;\n}\n\n.ddg-overlay .ddg-play-text-container {\n    width: 0px;\n    overflow: hidden;\n    float: left;\n    opacity: 0;\n    transition: all 0.15s linear;\n}\n\n.ddg-overlay .ddg-play-text {\n    line-height: 14px;\n    margin-top: 10px;\n    width: 200px;\n}\n\n.ddg-overlay .ddg-play-icon {\n    float: right;\n    width: 24px;\n    height: 20px;\n    padding: 6px 4px;\n}\n\n.ddg-overlay:not([data-size="fixed small"]):hover .ddg-play-text-container {\n    width: 80px;\n    opacity: 1;\n}\n\n.ddg-overlay[data-size^="video-player"].hidden {\n    display: none;\n}\n\n.ddg-overlay[data-size="video-player"] {\n    bottom: 145px;\n    right: 20px;\n    opacity: 1;\n    transition: opacity .2s;\n}\n\n.html5-video-player.playing-mode.ytp-autohide .ddg-overlay[data-size="video-player"] {\n    opacity: 0;\n}\n\n.html5-video-player.ad-showing .ddg-overlay[data-size="video-player"] {\n    display: none;\n}\n\n.html5-video-player.ytp-hide-controls .ddg-overlay[data-size="video-player"] {\n    display: none;\n}\n\n.ddg-overlay[data-size="video-player-with-title"] {\n    top: 40px;\n    left: 10px;\n}\n\n.ddg-overlay[data-size="video-player-with-paid-content"] {\n    top: 65px;\n    left: 11px;\n}\n\n.ddg-overlay[data-size="title"] {\n    position: relative;\n    margin: 0;\n    float: right;\n}\n\n.ddg-overlay[data-size="title"] .ddg-play-text-container {\n    width: 90px;\n}\n\n.ddg-overlay[data-size^="fixed"] {\n    position: absolute;\n    top: 0;\n    left: 0;\n    display: none;\n    z-index: 10;\n}\n\n#preview .ddg-overlay {\n    transition: transform 160ms ease-out 200ms;\n    /*TODO: scale needs to equal 1/--ytd-video-preview-initial-scale*/\n    transform: scale(1.15) translate(5px, 4px);\n}\n\n#preview ytd-video-preview[active] .ddg-overlay {\n    transform:scale(1) translate(0px, 0px);\n}\n';

  // src/features/duckplayer/assets/dax.svg
  var dax_default = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none"><path fill="#DE5833" fill-rule="evenodd" d="M16 32c8.837 0 16-7.163 16-16S24.837 0 16 0 0 7.163 0 16s7.163 16 16 16Z" clip-rule="evenodd"/><path fill="#DDD" fill-rule="evenodd" d="M18.25 27.938c0-.125.03-.154-.367-.946-1.056-2.115-2.117-5.096-1.634-7.019.088-.349-.995-12.936-1.76-13.341-.85-.453-1.898-1.172-2.855-1.332-.486-.078-1.123-.041-1.62.026-.089.012-.093.17-.008.2.327.11.724.302.958.593.044.055-.016.142-.086.144-.22.008-.62.1-1.148.549-.061.052-.01.148.068.133 1.134-.225 2.292-.114 2.975.506.044.04.021.113-.037.128-5.923 1.61-4.75 6.763-3.174 13.086 1.405 5.633 1.934 7.448 2.1 8.001a.18.18 0 0 0 .106.117c2.039.812 6.482.848 6.482-.533v-.313Z" clip-rule="evenodd"/><path fill="#fff" fill-rule="evenodd" d="M30.688 16c0 8.112-6.576 14.688-14.688 14.688-8.112 0-14.688-6.576-14.688-14.688C1.313 7.888 7.888 1.312 16 1.312c8.112 0 14.688 6.576 14.688 14.688ZM12.572 28.996a140.697 140.697 0 0 1-2.66-9.48L9.8 19.06v-.003C8.442 13.516 7.334 8.993 13.405 7.57c.055-.013.083-.08.046-.123-.697-.826-2.001-1.097-3.651-.528-.068.024-.127-.045-.085-.102.324-.446.956-.79 1.268-.94.065-.03.06-.125-.008-.146a6.968 6.968 0 0 0-.942-.225c-.093-.015-.101-.174-.008-.186 2.339-.315 4.781.387 6.007 1.931a.081.081 0 0 0 .046.029c4.488.964 4.81 8.058 4.293 8.382-.102.063-.429.027-.86-.021-1.746-.196-5.204-.583-2.35 4.736.028.053-.01.122-.068.132-1.604.25.438 5.258 1.953 8.58C25 27.71 29.437 22.374 29.437 16c0-7.421-6.016-13.438-13.437-13.438C8.579 2.563 2.562 8.58 2.562 16c0 6.237 4.25 11.481 10.01 12.996Z" clip-rule="evenodd"/><path fill="#3CA82B" d="M21.07 22.675c-.341-.159-1.655.783-2.527 1.507-.183-.258-.526-.446-1.301-.31-.678.117-1.053.28-1.22.563-1.07-.406-2.872-1.033-3.307-.428-.476.662.119 3.79.75 4.197.33.212 1.908-.802 2.732-1.502.133.188.347.295.787.284.665-.015 1.744-.17 1.912-.48a.341.341 0 0 0 .026-.066c.847.316 2.338.651 2.67.601.869-.13-.12-4.18-.522-4.366Z"/><path fill="#4CBA3C" d="M18.622 24.274a1.3 1.3 0 0 1 .09.2c.12.338.317 1.412.169 1.678-.15.265-1.115.393-1.711.403-.596.01-.73-.207-.851-.545-.097-.27-.144-.905-.143-1.269-.024-.539.173-.729 1.083-.876.674-.11 1.03.018 1.237.235.957-.714 2.553-1.722 2.709-1.538.777.918.875 3.105.707 3.985-.055.287-2.627-.285-2.627-.595 0-1.288-.334-1.642-.663-1.678ZM12.99 23.872c.21-.333 1.918.081 2.856.498 0 0-.193.873.114 1.901.09.301-2.157 1.64-2.45 1.41-.339-.267-.963-3.108-.52-3.809Z"/><path fill="#FC3" fill-rule="evenodd" d="M13.817 17.101c.138-.6.782-1.733 3.08-1.705 1.163-.005 2.606 0 3.563-.11a12.813 12.813 0 0 0 3.181-.773c.995-.38 1.348-.295 1.472-.068.136.25-.024.68-.372 1.077-.664.758-1.857 1.345-3.966 1.52-2.108.174-3.505-.392-4.106.529-.26.397-.06 1.333 1.98 1.628 2.755.397 5.018-.48 5.297.05.28.53-1.33 1.607-4.09 1.63-2.76.022-4.484-.967-5.095-1.458-.775-.624-1.123-1.533-.944-2.32Z" clip-rule="evenodd"/><g fill="#14307E" opacity=".8"><path d="M17.332 10.532c.154-.252.495-.447 1.054-.447.558 0 .821.222 1.003.47.037.05-.02.11-.076.085a29.677 29.677 0 0 1-.043-.018c-.204-.09-.455-.199-.884-.205-.46-.006-.75.109-.932.208-.062.033-.159-.034-.122-.093ZM11.043 10.854c.542-.226.968-.197 1.27-.126.063.015.107-.053.057-.094-.234-.189-.758-.423-1.44-.168-.61.227-.897.699-.899 1.009 0 .073.15.08.19.017.104-.167.28-.411.822-.638Z"/><path fill-rule="evenodd" d="M18.86 13.98a.867.867 0 0 1-.868-.865.867.867 0 0 1 1.737 0 .867.867 0 0 1-.869.865Zm.612-1.152a.225.225 0 0 0-.45 0 .225.225 0 0 0 .45 0ZM13.106 13.713a1.01 1.01 0 0 1-1.012 1.01 1.011 1.011 0 0 1-1.013-1.01c0-.557.454-1.009 1.013-1.009.558 0 1.012.452 1.012 1.01Zm-.299-.334a.262.262 0 0 0-.524 0 .262.262 0 0 0 .524 0Z" clip-rule="evenodd"/></g></svg>';

  // src/dom-utils.js
  function escapeXML(str) {
    const replacements = {
      "&": "&amp;",
      '"': "&quot;",
      "'": "&apos;",
      "<": "&lt;",
      ">": "&gt;"
    };
    return String(str).replace(/[&"'<>]/g, (m) => (
      /** @type {string} */
      replacements[m]
    ));
  }
  var Template = class _Template {
    /**
     * @param {readonly string[]} strings
     * @param {unknown[]} values
     */
    constructor(strings, values) {
      this.values = values;
      this.strings = strings;
    }
    /**
     * @param {unknown} value
     * @returns {string | Template}
     */
    potentiallyEscape(value) {
      if (typeof value === "object") {
        if (value instanceof Array) {
          return value.map((val) => this.potentiallyEscape(val)).join("");
        }
        if (value instanceof _Template) {
          return value;
        }
        throw new Error("Unknown object to escape");
      }
      return escapeXML(
        /** @type {string} */
        value
      );
    }
    toString() {
      const result = [];
      for (const [i, string] of this.strings.entries()) {
        result.push(string);
        if (i < this.values.length) {
          result.push(this.potentiallyEscape(this.values[i]));
        }
      }
      return result.join("");
    }
  };
  function html(strings, ...values) {
    return new Template(strings, values);
  }
  function trustedUnsafe(string) {
    return html([string]);
  }
  function createPolicy() {
    if (
      /** @type {any} */
      globalThis.trustedTypes
    ) {
      return (
        /** @type {any} */
        globalThis.trustedTypes?.createPolicy?.("ddg-default", { createHTML: (s) => s })
      );
    }
    return {
      createHTML: (s) => s
    };
  }

  // src/features/duckplayer/text.js
  var text = {
    playText: {
      title: "Duck Player"
    },
    videoOverlayTitle: {
      title: "Tired of targeted YouTube ads and recommendations?"
    },
    videoOverlayTitle2: {
      title: "Turn on Duck Player to watch without targeted ads"
    },
    videoOverlayTitle3: {
      title: "Drowning in ads on YouTube? {newline} Turn on Duck Player."
    },
    videoOverlaySubtitle: {
      title: "provides a clean viewing experience without personalized ads and prevents viewing activity from influencing your YouTube recommendations."
    },
    videoOverlaySubtitle2: {
      title: "What you watch in DuckDuckGo won\u2019t influence your recommendations on YouTube."
    },
    videoButtonOpen: {
      title: "Watch in Duck Player"
    },
    videoButtonOpen2: {
      title: "Turn On Duck Player"
    },
    videoButtonOptOut: {
      title: "Watch Here"
    },
    videoButtonOptOut2: {
      title: "No Thanks"
    },
    rememberLabel: {
      title: "Remember my choice"
    }
  };
  var i18n = {
    /**
     * @param {keyof text} name
     */
    t(name) {
      if (!text.hasOwnProperty(name)) {
        console.error(`missing key ${name}`);
        return "missing";
      }
      const match = text[name];
      if (!match.title) {
        return "missing";
      }
      return match.title;
    }
  };
  var overlayCopyVariants = {
    default: {
      title: i18n.t("videoOverlayTitle2"),
      subtitle: i18n.t("videoOverlaySubtitle2"),
      buttonOptOut: i18n.t("videoButtonOptOut2"),
      buttonOpen: i18n.t("videoButtonOpen2"),
      rememberLabel: i18n.t("rememberLabel")
    }
  };
  var mobileStrings = (lookup) => {
    return {
      title: lookup.videoOverlayTitle2 ?? "",
      subtitle: lookup.videoOverlaySubtitle2 ?? "",
      buttonOptOut: lookup.videoButtonOptOut2 ?? "",
      buttonOpen: lookup.videoButtonOpen2 ?? "",
      rememberLabel: lookup.rememberLabel ?? ""
    };
  };

  // src/features/duckplayer/icon-overlay.js
  var IconOverlay = class {
    constructor() {
      __publicField(this, "sideEffects", new SideEffects());
      __publicField(this, "policy", createPolicy());
      /** @type {HTMLElement | null} */
      __publicField(this, "element", null);
      /**
       * Special class used for the overlay hover. For hovering, we use a
       * single element and move it around to the hovered video element.
       */
      __publicField(this, "HOVER_CLASS", "ddg-overlay-hover");
      __publicField(this, "OVERLAY_CLASS", "ddg-overlay");
      __publicField(this, "CSS_OVERLAY_MARGIN_TOP", 5);
      __publicField(this, "CSS_OVERLAY_HEIGHT", 32);
      /** @type {HTMLElement | null} */
      __publicField(this, "currentVideoElement", null);
      __publicField(this, "hoverOverlayVisible", false);
    }
    /**
     * Creates an Icon Overlay.
     * @param {string} size - currently kind-of unused
     * @param {string} href - what, if any, href to set the link to by default.
     * @param {string} [extraClass] - whether to add any extra classes, such as hover
     * @returns {HTMLElement}
     */
    create(size, href, extraClass) {
      const overlayElement = document.createElement("div");
      overlayElement.setAttribute("class", "ddg-overlay" + (extraClass ? " " + extraClass : ""));
      overlayElement.setAttribute("data-size", size);
      const svgIcon = trustedUnsafe(dax_default);
      const safeString = html` <a class="ddg-play-privately" href="#">
            <div class="ddg-dax">${svgIcon}</div>
            <div class="ddg-play-text-container">
                <div class="ddg-play-text">${i18n.t("playText")}</div>
            </div>
        </a>`.toString();
      overlayElement.innerHTML = this.policy.createHTML(safeString);
      overlayElement.querySelector("a.ddg-play-privately")?.setAttribute("href", href);
      return overlayElement;
    }
    /**
     * Util to return the hover overlay
     * @returns {HTMLElement | null}
     */
    getHoverOverlay() {
      return document.querySelector("." + this.HOVER_CLASS);
    }
    /**
     * Moves the hover overlay to a specified videoElement
     * @param {HTMLElement} videoElement - which element to move it to
     */
    moveHoverOverlayToVideoElement(videoElement) {
      const overlay = this.getHoverOverlay();
      if (overlay === null || this.videoScrolledOutOfViewInPlaylist(videoElement)) {
        return;
      }
      const videoElementOffset = this.getElementOffset(videoElement);
      overlay.setAttribute(
        "style",
        "top: " + videoElementOffset.top + "px;left: " + videoElementOffset.left + "px;display:block;"
      );
      overlay.setAttribute("data-size", "fixed " + this.getThumbnailSize(videoElement));
      const href = videoElement.getAttribute("href");
      if (href) {
        const privateUrl = VideoParams.fromPathname(href)?.toPrivatePlayerUrl();
        if (overlay && privateUrl) {
          overlay.querySelector("a")?.setAttribute("href", privateUrl);
        }
      }
      this.hoverOverlayVisible = true;
      this.currentVideoElement = videoElement;
    }
    /**
     * Returns true if the videoElement is scrolled out of view in a playlist. (In these cases
     * we don't want to show the overlay.)
     * @param {HTMLElement} videoElement
     * @returns {boolean}
     */
    videoScrolledOutOfViewInPlaylist(videoElement) {
      const inPlaylist = videoElement.closest("#items.playlist-items");
      if (inPlaylist) {
        const video = videoElement.getBoundingClientRect();
        const playlist = inPlaylist.getBoundingClientRect();
        const videoOutsideTop = video.top + this.CSS_OVERLAY_MARGIN_TOP < playlist.top;
        const videoOutsideBottom = video.top + this.CSS_OVERLAY_HEIGHT + this.CSS_OVERLAY_MARGIN_TOP > playlist.bottom;
        if (videoOutsideTop || videoOutsideBottom) {
          return true;
        }
      }
      return false;
    }
    /**
     * Return the offset of an HTML Element
     * @param {HTMLElement} el
     * @returns {Object}
     */
    getElementOffset(el) {
      const box = el.getBoundingClientRect();
      const docElem = document.documentElement;
      return {
        top: box.top + window.pageYOffset - docElem.clientTop,
        left: box.left + window.pageXOffset - docElem.clientLeft
      };
    }
    /**
     * Hides the hover overlay element, but only if mouse pointer is outside of the hover overlay element
     */
    hideHoverOverlay(event, force) {
      const overlay = this.getHoverOverlay();
      const toElement = event.toElement;
      if (overlay) {
        if (toElement === overlay || overlay.contains(toElement) || force) {
          return;
        }
        this.hideOverlay(overlay);
        this.hoverOverlayVisible = false;
      }
    }
    /**
     * Util for hiding an overlay
     * @param {HTMLElement} overlay
     */
    hideOverlay(overlay) {
      overlay.setAttribute("style", "display:none;");
    }
    /**
     * Appends the Hover Overlay to the page. This is the one that is shown on hover of any video thumbnail.
     * More performant / clean than adding an overlay to each and every video thumbnail. Also it prevents triggering
     * the video hover preview on the homepage if the user hovers the overlay, because user is no longer hovering
     * inside a video thumbnail when hovering the overlay. Nice.
     * @param {(href: string) => void} onClick
     */
    appendHoverOverlay(onClick) {
      this.sideEffects.add("Adding the re-usable overlay to the page ", () => {
        const cleanUpCSS = this.loadCSS();
        const element = this.create("fixed", "", this.HOVER_CLASS);
        document.body.appendChild(element);
        this.addClickHandler(element, onClick);
        return () => {
          element.remove();
          cleanUpCSS();
        };
      });
    }
    loadCSS() {
      const id = "__ddg__icon";
      const style = document.head.querySelector(`#${id}`);
      if (!style) {
        const style2 = document.createElement("style");
        style2.id = id;
        style2.textContent = styles_default;
        document.head.appendChild(style2);
      }
      return () => {
        const style2 = document.head.querySelector(`#${id}`);
        if (style2) {
          document.head.removeChild(style2);
        }
      };
    }
    /**
     * @param {HTMLElement} container
     * @param {string} href
     * @param {(href: string) => void} onClick
     */
    appendSmallVideoOverlay(container, href, onClick) {
      this.sideEffects.add("Adding a small overlay for the video player", () => {
        const cleanUpCSS = this.loadCSS();
        const element = this.create("video-player", href, "hidden");
        this.addClickHandler(element, onClick);
        container.appendChild(element);
        element.classList.remove("hidden");
        return () => {
          element?.remove();
          cleanUpCSS();
        };
      });
    }
    getThumbnailSize(videoElement) {
      const imagesByArea = {};
      Array.from(videoElement.querySelectorAll("img")).forEach((image) => {
        imagesByArea[image.offsetWidth * image.offsetHeight] = image;
      });
      const largestImage = Math.max.apply(this, Object.keys(imagesByArea).map(Number));
      const getSizeType = (width, height) => {
        if (width < 123 + 10) {
          return "small";
        } else if (width < 300 && height < 175) {
          return "medium";
        } else {
          return "large";
        }
      };
      return getSizeType(imagesByArea[largestImage].offsetWidth, imagesByArea[largestImage].offsetHeight);
    }
    /**
     * Handle when dax is clicked - prevent propagation
     * so no further listeners see this
     *
     * @param {HTMLElement} element - the wrapping div
     * @param {(href: string) => void} callback - the function to execute following a click
     */
    addClickHandler(element, callback) {
      element.addEventListener("click", (event) => {
        event.preventDefault();
        event.stopImmediatePropagation();
        const link = (
          /** @type {HTMLElement} */
          event.target.closest("a")
        );
        const href = link?.getAttribute("href");
        if (href) {
          callback(href);
        }
      });
    }
    destroy() {
      this.sideEffects.destroy();
    }
  };

  // ../build/locales/duckplayer-locales.js
  var duckplayer_locales_default = `{"bg":{"overlays.json":{"videoOverlayTitle2":"\u0412\u043A\u043B\u044E\u0447\u0435\u0442\u0435 Duck Player, \u0437\u0430 \u0434\u0430 \u0433\u043B\u0435\u0434\u0430\u0442\u0435 \u0431\u0435\u0437 \u043D\u0430\u0441\u043E\u0447\u0435\u043D\u0438 \u0440\u0435\u043A\u043B\u0430\u043C\u0438","videoButtonOpen2":"\u0412\u043A\u043B\u044E\u0447\u0432\u0430\u043D\u0435 \u043D\u0430 Duck Player","videoButtonOptOut2":"\u041D\u0435, \u0431\u043B\u0430\u0433\u043E\u0434\u0430\u0440\u044F","rememberLabel":"\u0417\u0430\u043F\u043E\u043C\u043D\u0438 \u043C\u043E\u044F \u0438\u0437\u0431\u043E\u0440"}},"cs":{"overlays.json":{"videoOverlayTitle2":"Zapn\u011Bte si Duck Player a\xA0sledujte videa bez c\xEDlen\xFDch reklam","videoButtonOpen2":"Zapni si Duck Player","videoButtonOptOut2":"Ne, d\u011Bkuji","rememberLabel":"Zapamatovat mou volbu"}},"da":{"overlays.json":{"videoOverlayTitle2":"Sl\xE5 Duck Player til for at se indhold uden m\xE5lrettede reklamer","videoButtonOpen2":"Sl\xE5 Duck Player til","videoButtonOptOut2":"Nej tak.","rememberLabel":"Husk mit valg"}},"de":{"overlays.json":{"videoOverlayTitle2":"Aktiviere den Duck Player, um ohne gezielte Werbung zu schauen","videoButtonOpen2":"Duck Player aktivieren","videoButtonOptOut2":"Nein, danke","rememberLabel":"Meine Auswahl merken"}},"el":{"overlays.json":{"videoOverlayTitle2":"\u0395\u03BD\u03B5\u03C1\u03B3\u03BF\u03C0\u03BF\u03B9\u03AE\u03C3\u03C4\u03B5 \u03C4\u03BF Duck Player \u03B3\u03B9\u03B1 \u03C0\u03B1\u03C1\u03B1\u03BA\u03BF\u03BB\u03BF\u03CD\u03B8\u03B7\u03C3\u03B7 \u03C7\u03C9\u03C1\u03AF\u03C2 \u03C3\u03C4\u03BF\u03C7\u03B5\u03C5\u03BC\u03AD\u03BD\u03B5\u03C2 \u03B4\u03B9\u03B1\u03C6\u03B7\u03BC\u03AF\u03C3\u03B5\u03B9\u03C2","videoButtonOpen2":"\u0395\u03BD\u03B5\u03C1\u03B3\u03BF\u03C0\u03BF\u03AF\u03B7\u03C3\u03B7 \u03C4\u03BF\u03C5 Duck Player","videoButtonOptOut2":"\u038C\u03C7\u03B9, \u03B5\u03C5\u03C7\u03B1\u03C1\u03B9\u03C3\u03C4\u03CE","rememberLabel":"\u0398\u03C5\u03BC\u03B7\u03B8\u03B5\u03AF\u03C4\u03B5 \u03C4\u03B7\u03BD \u03B5\u03C0\u03B9\u03BB\u03BF\u03B3\u03AE \u03BC\u03BF\u03C5"}},"en":{"native.json":{"unknownErrorHeading2":"Duck Player can\u2019t load this video","unknownErrorMessage2a":"This video can\u2019t be viewed outside of YouTube.","unknownErrorMessage2b":"You can still watch this video on YouTube, but without the added privacy of Duck Player.","ageRestrictedErrorHeading2":"Sorry, this video is age-restricted","ageRestrictedErrorMessage2a":"To watch age-restricted videos, you need to sign in to YouTube to verify your age.","ageRestrictedErrorMessage2b":"You can still watch this video, but you\u2019ll have to sign in and watch it on YouTube without the added privacy of Duck Player.","noEmbedErrorHeading2":"Sorry, this video can only be played on YouTube","noEmbedErrorMessage2a":"The creator of this video has chosen not to allow it to be viewed on other sites.","noEmbedErrorMessage2b":"You can still watch it on YouTube, but without the added privacy of Duck Player.","blockedVideoErrorHeading":"YouTube won\u2019t let Duck Player load this video","blockedVideoErrorMessage1":"YouTube doesn\u2019t allow this video to be viewed outside of YouTube.","blockedVideoErrorMessage2":"You can still watch this video on YouTube, but without the added privacy of Duck Player.","signInRequiredErrorHeading2":"Sorry, YouTube thinks you\u2019re a bot","signInRequiredErrorMessage1":"YouTube is blocking this video from loading. If you\u2019re using a VPN, try turning it off and reloading this page.","signInRequiredErrorMessage2":"If this doesn\u2019t work, you can still watch this video on YouTube, but without the added privacy of Duck Player.","signInRequiredErrorMessage2a":"This can happen if you\u2019re using a VPN. Try turning the VPN off or switching server locations and reloading this page.","signInRequiredErrorMessage2b":"If that doesn\u2019t work, you\u2019ll have to sign in and watch this video on YouTube without the added privacy of Duck Player."},"overlays.json":{"videoOverlayTitle2":"Turn on Duck Player to watch without targeted ads","videoButtonOpen2":"Turn On Duck Player","videoButtonOptOut2":"No Thanks","rememberLabel":"Remember my choice"}},"es":{"overlays.json":{"videoOverlayTitle2":"Activa Duck Player para ver sin anuncios personalizados","videoButtonOpen2":"Activar Duck Player","videoButtonOptOut2":"No, gracias","rememberLabel":"Recordar mi elecci\xF3n"}},"et":{"overlays.json":{"videoOverlayTitle2":"Sihitud reklaamideta vaatamiseks l\xFClita sisse Duck Player","videoButtonOpen2":"L\xFClita Duck Player sisse","videoButtonOptOut2":"Ei ait\xE4h","rememberLabel":"J\xE4ta mu valik meelde"}},"fi":{"overlays.json":{"videoOverlayTitle2":"Jos haluat katsoa ilman kohdennettuja mainoksia, ota Duck Player k\xE4ytt\xF6\xF6n","videoButtonOpen2":"Ota Duck Player k\xE4ytt\xF6\xF6n","videoButtonOptOut2":"Ei kiitos","rememberLabel":"Muista valintani"}},"fr":{"overlays.json":{"videoOverlayTitle2":"Activez Duck Player pour une vid\xE9o sans publicit\xE9s cibl\xE9es","videoButtonOpen2":"Activez Duck Player","videoButtonOptOut2":"Non merci","rememberLabel":"M\xE9moriser mon choix"}},"hr":{"overlays.json":{"videoOverlayTitle2":"Uklju\u010Di Duck Player za gledanje bez ciljanih oglasa","videoButtonOpen2":"Uklju\u010Di Duck Player","videoButtonOptOut2":"Ne, hvala","rememberLabel":"Zapamti moj izbor"}},"hu":{"overlays.json":{"videoOverlayTitle2":"Kapcsold be a Duck Playert, hogy c\xE9lzott hirdet\xE9sek n\xE9lk\xFCl vide\xF3zhass","videoButtonOpen2":"Duck Player bekapcsol\xE1sa","videoButtonOptOut2":"Nem, k\xF6sz\xF6n\xF6m","rememberLabel":"V\xE1lasztott be\xE1ll\xEDt\xE1s megjegyz\xE9se"}},"it":{"overlays.json":{"videoOverlayTitle2":"Attiva Duck Player per guardare senza annunci personalizzati","videoButtonOpen2":"Attiva Duck Player","videoButtonOptOut2":"No, grazie","rememberLabel":"Ricorda la mia scelta"}},"lt":{"overlays.json":{"videoOverlayTitle2":"\u012Ejunkite \u201EDuck Player\u201C, kad gal\u0117tum\u0117te \u017Ei\u016Br\u0117ti be tikslini\u0173 reklam\u0173","videoButtonOpen2":"\u012Ejunkite \u201EDuck Player\u201C","videoButtonOptOut2":"Ne, d\u0117koju","rememberLabel":"\u012Esiminti mano pasirinkim\u0105"}},"lv":{"overlays.json":{"videoOverlayTitle2":"Iesl\u0113dz Duck Player, lai skat\u012Btos bez m\u0113r\u0137\u0113t\u0101m rekl\u0101m\u0101m","videoButtonOpen2":"Iesl\u0113gt Duck Player","videoButtonOptOut2":"N\u0113, paldies","rememberLabel":"Atcer\u0113ties manu izv\u0113li"}},"nb":{"overlays.json":{"videoOverlayTitle2":"Sl\xE5 p\xE5 Duck Player for \xE5 se p\xE5 uten m\xE5lrettede annonser","videoButtonOpen2":"Sl\xE5 p\xE5 Duck Player","videoButtonOptOut2":"Nei takk","rememberLabel":"Husk valget mitt"}},"nl":{"overlays.json":{"videoOverlayTitle2":"Zet Duck Player aan om te kijken zonder gerichte advertenties","videoButtonOpen2":"Duck Player aanzetten","videoButtonOptOut2":"Nee, bedankt","rememberLabel":"Mijn keuze onthouden"}},"pl":{"overlays.json":{"videoOverlayTitle2":"W\u0142\u0105cz Duck Player, aby ogl\u0105da\u0107 bez reklam ukierunkowanych","videoButtonOpen2":"W\u0142\u0105cz Duck Player","videoButtonOptOut2":"Nie, dzi\u0119kuj\u0119","rememberLabel":"Zapami\u0119taj m\xF3j wyb\xF3r"}},"pt":{"overlays.json":{"videoOverlayTitle2":"Ativa o Duck Player para ver sem an\xFAncios personalizados","videoButtonOpen2":"Ligar o Duck Player","videoButtonOptOut2":"N\xE3o, obrigado","rememberLabel":"Memorizar a minha op\xE7\xE3o"}},"ro":{"overlays.json":{"videoOverlayTitle2":"Activeaz\u0103 Duck Player pentru a viziona f\u0103r\u0103 reclame direc\u021Bionate","videoButtonOpen2":"Activeaz\u0103 Duck Player","videoButtonOptOut2":"Nu, mul\u021Bumesc","rememberLabel":"Re\u021Bine alegerea mea"}},"ru":{"overlays.json":{"videoOverlayTitle2":"Duck Player\xA0\u2014 \u043F\u0440\u043E\u0441\u043C\u043E\u0442\u0440 \u0431\u0435\u0437 \u0446\u0435\u043B\u0435\u0432\u043E\u0439 \u0440\u0435\u043A\u043B\u0430\u043C\u044B","videoButtonOpen2":"\u0412\u043A\u043B\u044E\u0447\u0438\u0442\u044C Duck Player","videoButtonOptOut2":"\u041D\u0435\u0442, \u0441\u043F\u0430\u0441\u0438\u0431\u043E","rememberLabel":"\u0417\u0430\u043F\u043E\u043C\u043D\u0438\u0442\u044C \u0432\u044B\u0431\u043E\u0440"}},"sk":{"overlays.json":{"videoOverlayTitle2":"Zapnite Duck Player a pozerajte bez cielen\xFDch rekl\xE1m","videoButtonOpen2":"Zapn\xFA\u0165 prehr\xE1va\u010D Duck Player","videoButtonOptOut2":"Nie, \u010Fakujem","rememberLabel":"Zapam\xE4ta\u0165 si moju vo\u013Ebu"}},"sl":{"overlays.json":{"videoOverlayTitle2":"Vklopite predvajalnik Duck Player za gledanje brez ciljanih oglasov","videoButtonOpen2":"Vklopi predvajalnik Duck Player","videoButtonOptOut2":"Ne, hvala","rememberLabel":"Zapomni si mojo izbiro"}},"sv":{"overlays.json":{"videoOverlayTitle2":"Aktivera Duck Player f\xF6r att titta utan riktade annonser","videoButtonOpen2":"Aktivera Duck Player","videoButtonOptOut2":"Nej tack","rememberLabel":"Kom ih\xE5g mitt val"}},"tr":{"overlays.json":{"videoOverlayTitle2":"Hedeflenmi\u015F reklamlar olmadan izlemek i\xE7in Duck Player'\u0131 a\xE7\u0131n","videoButtonOpen2":"Duck Player'\u0131 A\xE7","videoButtonOptOut2":"Hay\u0131r Te\u015Fekk\xFCrler","rememberLabel":"Se\xE7imimi hat\u0131rla"}}}`;

  // src/features/duckplayer/environment.js
  var Environment = class {
    /**
     * @param {object} params
     * @param {{name: string}} params.platform
     * @param {boolean|null|undefined} [params.debug]
     * @param {ImportMeta['injectName']} params.injectName
     * @param {string} params.locale
     */
    constructor(params) {
      __publicField(this, "allowedProxyOrigins", ["duckduckgo.com"]);
      __publicField(this, "_strings", JSON.parse(duckplayer_locales_default));
      this.debug = Boolean(params.debug);
      this.injectName = params.injectName;
      this.platform = params.platform;
      this.locale = params.locale;
    }
    /**
     * @param {"overlays.json" | "native.json"} named
     * @returns {Record<string, string>}
     */
    strings(named) {
      const matched = this._strings[this.locale];
      if (matched) return matched[named];
      return this._strings.en[named];
    }
    /**
     * This is the URL of the page that the user is currently on
     * It's abstracted so that we can mock it in tests
     * @return {string}
     */
    getPlayerPageHref() {
      if (this.debug) {
        const url = new URL(window.location.href);
        if (url.hostname === "www.youtube.com") return window.location.href;
        if (url.searchParams.has("v")) {
          const base = new URL("/watch", "https://youtube.com");
          base.searchParams.set("v", url.searchParams.get("v") || "");
          return base.toString();
        }
        return "https://youtube.com/watch?v=123";
      }
      return window.location.href;
    }
    /**
     * @param {string} videoId
     * @returns {string}
     */
    getLargeThumbnailSrc(videoId) {
      const url = new URL(`/vi/${videoId}/maxresdefault.jpg`, "https://i.ytimg.com");
      return url.href;
    }
    /**
     * @param {string} href
     */
    setHref(href) {
      window.location.href = href;
    }
    hasOneTimeOverride() {
      try {
        if (window.location.hash !== "#ddg-play") return false;
        if (typeof document.referrer !== "string") return false;
        if (document.referrer.length === 0) return false;
        const { hostname } = new URL(document.referrer);
        const isAllowed = this.allowedProxyOrigins.includes(hostname);
        return isAllowed;
      } catch (e) {
        console.error(e);
      }
      return false;
    }
    isIntegrationMode() {
      return this.debug === true && this.injectName === "integration";
    }
    isTestMode() {
      return this.debug === true;
    }
    get opensVideoOverlayLinksViaMessage() {
      return this.platform.name !== "windows";
    }
    /**
     * @return {boolean}
     */
    get isMobile() {
      return this.platform.name === "ios" || this.platform.name === "android";
    }
    /**
     * @return {boolean}
     */
    get isDesktop() {
      return !this.isMobile;
    }
    /**
     * @return {'desktop' | 'mobile'}
     */
    get layout() {
      if (this.platform.name === "ios" || this.platform.name === "android") {
        return "mobile";
      }
      return "desktop";
    }
  };

  // src/features/duckplayer/thumbnails.js
  var Thumbnails = class {
    /**
     * @param {ThumbnailParams} params
     */
    constructor(params) {
      __publicField(this, "sideEffects", new SideEffects());
      this.settings = params.settings;
      this.messages = params.messages;
      this.environment = params.environment;
    }
    /**
     * Perform side effects
     */
    init() {
      this.sideEffects.add("showing overlays on hover", () => {
        const { selectors } = this.settings;
        const parentNode = document.documentElement || document.body;
        const icon = new IconOverlay();
        icon.appendHoverOverlay((href) => {
          if (this.environment.opensVideoOverlayLinksViaMessage) {
            this.messages.sendPixel(new Pixel({ name: "play.use.thumbnail" }));
          }
          this.messages.openDuckPlayer(new OpenInDuckPlayerMsg({ href }));
        });
        let clicked = false;
        const clickHandler = (e) => {
          const overlay = (
            /** @type {HTMLElement | null} */
            icon.getHoverOverlay()
          );
          const target = e.target;
          if (overlay && target instanceof Node && overlay.contains(target)) {
          } else if (overlay) {
            clicked = true;
            icon.hideOverlay(overlay);
            icon.hoverOverlayVisible = false;
            setTimeout(() => {
              clicked = false;
            }, 0);
          }
        };
        parentNode.addEventListener("click", clickHandler, true);
        const removeOverlay = () => {
          const overlay = (
            /** @type {HTMLElement | null} */
            icon.getHoverOverlay()
          );
          if (overlay) {
            icon.hideOverlay(overlay);
            icon.hoverOverlayVisible = false;
          }
        };
        const appendOverlay = (element) => {
          if (element && element.isConnected) {
            icon.moveHoverOverlayToVideoElement(element);
          }
        };
        const mouseOverHandler = (e) => {
          if (clicked) return;
          const hoverElement = findElementFromEvent(selectors.thumbLink, selectors.hoverExcluded, e);
          const validLink = isValidLink(hoverElement, selectors.excludedRegions);
          if (!hoverElement || !validLink) {
            return removeOverlay();
          }
          if (hoverElement.querySelector("a[href]")) {
            return removeOverlay();
          }
          if (!hoverElement.querySelector("img")) {
            return removeOverlay();
          }
          const target = e.target;
          if (target === hoverElement || target instanceof Node && hoverElement?.contains(target)) {
            return appendOverlay(hoverElement);
          }
          const matched = target instanceof Element && selectors.allowedEventTargets.find((css) => target.matches(css));
          if (matched) {
            appendOverlay(hoverElement);
          }
        };
        parentNode.addEventListener("mouseover", mouseOverHandler, true);
        return () => {
          parentNode.removeEventListener("mouseover", mouseOverHandler, true);
          parentNode.removeEventListener("click", clickHandler, true);
          icon.destroy();
        };
      });
    }
    destroy() {
      this.sideEffects.destroy();
    }
  };
  var ClickInterception = class {
    /**
     * @param {ThumbnailParams} params
     */
    constructor(params) {
      __publicField(this, "sideEffects", new SideEffects());
      this.settings = params.settings;
      this.messages = params.messages;
      this.environment = params.environment;
    }
    /**
     * Perform side effects
     */
    init() {
      this.sideEffects.add("intercepting clicks", () => {
        const { selectors } = this.settings;
        const parentNode = document.documentElement || document.body;
        const clickHandler = (e) => {
          const elementInStack = findElementFromEvent(selectors.thumbLink, selectors.clickExcluded, e);
          const validLink = isValidLink(elementInStack, selectors.excludedRegions);
          const block = (href) => {
            e.preventDefault();
            e.stopImmediatePropagation();
            this.messages.openDuckPlayer({ href });
          };
          if (!validLink) {
            return;
          }
          const target = e.target;
          if (target === elementInStack || target instanceof Node && elementInStack?.contains(target)) {
            return block(validLink);
          }
          const matched = target instanceof Element && selectors.allowedEventTargets.find((css) => target.matches(css));
          if (matched) {
            block(validLink);
          }
        };
        parentNode.addEventListener("click", clickHandler, true);
        return () => {
          parentNode.removeEventListener("click", clickHandler, true);
        };
      });
    }
    destroy() {
      this.sideEffects.destroy();
    }
  };
  function findElementFromEvent(selector, excludedSelectors, e) {
    let matched = null;
    const fastPath = excludedSelectors.length === 0;
    for (const element of document.elementsFromPoint(e.clientX, e.clientY)) {
      if (excludedSelectors.some((ex) => element.matches(ex))) {
        return null;
      }
      if (element.matches(selector)) {
        matched = /** @type {HTMLElement} */
        element;
        if (fastPath) return matched;
      }
    }
    return matched;
  }
  function isValidLink(element, excludedRegions) {
    if (!element) return null;
    const existsInExcludedParent = excludedRegions.some((selector) => {
      for (const parent of document.querySelectorAll(selector)) {
        if (parent.contains(element)) return true;
      }
      return false;
    });
    if (existsInExcludedParent) return null;
    if (!("href" in element) || typeof element.href !== "string") return null;
    const href = element.href;
    if (typeof href !== "string") return null;
    return VideoParams.fromHref(href)?.toPrivatePlayerUrl();
  }

  // src/features/duckplayer/poster.js
  async function paintFirstUsablePoster(target, candidates, { signal, onResult } = {}) {
    const probes = candidates.map((candidate) => {
      const url = safePosterUrl(candidate.url);
      return url ? probe(url, candidate.verify, signal) : Promise.resolve(null);
    });
    for (const pending of probes) {
      const url = await pending;
      if (signal?.aborted) return;
      if (!url) continue;
      target.style.backgroundImage = `url("${url}")`;
      target.style.backgroundSize = "cover";
      return onResult?.(url);
    }
    if (!signal?.aborted) onResult?.(null);
  }
  async function probe(url, verify, signal) {
    if (verify && !await headIsOk(url, signal)) return null;
    if (!await imageLoads(url)) return null;
    return url;
  }
  async function headIsOk(url, signal) {
    try {
      return (await fetch(url, { method: "HEAD", signal })).ok;
    } catch {
      return false;
    }
  }
  function imageLoads(url) {
    return new Promise((resolve) => {
      const img = new Image();
      img.onload = () => resolve(true);
      img.onerror = () => resolve(false);
      img.src = url;
    });
  }
  function safePosterUrl(url) {
    try {
      const parsed = new URL2(url, window.location.href);
      if (parsed.protocol !== "https:") return null;
      return parsed.href;
    } catch {
      return null;
    }
  }
  function appendImageAsBackground(parent, targetSelector, imageUrl) {
    const target = parent.querySelector(targetSelector);
    if (!(target instanceof HTMLElement)) {
      return console.warn("could not find child with selector", targetSelector, "from", parent);
    }
    void paintFirstUsablePoster(target, [{ url: imageUrl, verify: true }], {
      onResult: (paintedUrl) => {
        parent.dataset.thumbLoaded = String(Boolean(paintedUrl));
        if (paintedUrl) parent.dataset.thumbSrc = paintedUrl;
        else parent.dataset.error = String(true);
      }
    });
  }

  // src/features/duckplayer/assets/video-overlay.css
  var video_overlay_default = '/* -- VIDEO PLAYER OVERLAY */\n:host {\n    position: absolute;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    color: white;\n    z-index: 10000;\n}\n:host * {\n    font-family: system, -apple-system, system-ui, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif, "Apple Color Emoji", "Segoe UI Emoji", "Segoe UI Symbol";\n}\n.ddg-video-player-overlay {\n    font-size: 13px;\n    font-weight: 400;\n    line-height: 16px;\n    text-align: center;\n\n    position: absolute;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    color: white;\n    z-index: 10000;\n}\n\n.ddg-eyeball svg {\n    width: 60px;\n    height: 60px;\n}\n\n.ddg-vpo-bg {\n    position: absolute;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    color: white;\n    text-align: center;\n    background: black;\n}\n\n.ddg-vpo-bg:after {\n    content: " ";\n    position: absolute;\n    display: block;\n    width: 100%;\n    height: 100%;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    background: rgba(0,0,0,1); /* this gets overriden if the background image can be found */\n    color: white;\n    text-align: center;\n}\n\n.ddg-video-player-overlay[data-thumb-loaded="true"] .ddg-vpo-bg:after {\n    background: rgba(0,0,0,0.75);\n}\n\n.ddg-vpo-content {\n    position: relative;\n    top: 50%;\n    transform: translate(-50%, -50%);\n    left: 50%;\n    max-width: 90%;\n}\n\n.ddg-vpo-eyeball {\n    margin-bottom: 18px;\n}\n\n.ddg-vpo-title {\n    font-size: 22px;\n    font-weight: 400;\n    line-height: 26px;\n    margin-top: 25px;\n}\n\n.ddg-vpo-text {\n    margin-top: 16px;\n    width: 496px;\n    margin-left: auto;\n    margin-right: auto;\n}\n\n.ddg-vpo-text b {\n    font-weight: 600;\n}\n\n.ddg-vpo-buttons {\n    margin-top: 25px;\n}\n.ddg-vpo-buttons > * {\n    display: inline-block;\n    margin: 0;\n    padding: 0;\n}\n\n.ddg-vpo-button {\n    color: white;\n    padding: 9px 16px;\n    font-size: 13px;\n    border-radius: 8px;\n    font-weight: 600;\n    display: inline-block;\n    text-decoration: none;\n}\n\n.ddg-vpo-button + .ddg-vpo-button {\n    margin-left: 10px;\n}\n\n.ddg-vpo-cancel {\n    background: #585b58;\n    border: 0.5px solid rgba(40, 145, 255, 0.05);\n    box-shadow: 0px 0px 0px 0.5px rgba(0, 0, 0, 0.1), 0px 0px 1px rgba(0, 0, 0, 0.05), 0px 1px 1px rgba(0, 0, 0, 0.2), inset 0px 0.5px 0px rgba(255, 255, 255, 0.2), inset 0px 1px 0px rgba(255, 255, 255, 0.05);\n}\n\n.ddg-vpo-open {\n    background: #3969EF;\n    border: 0.5px solid rgba(40, 145, 255, 0.05);\n    box-shadow: 0px 0px 0px 0.5px rgba(0, 0, 0, 0.1), 0px 0px 1px rgba(0, 0, 0, 0.05), 0px 1px 1px rgba(0, 0, 0, 0.2), inset 0px 0.5px 0px rgba(255, 255, 255, 0.2), inset 0px 1px 0px rgba(255, 255, 255, 0.05);\n}\n\n.ddg-vpo-open:hover {\n    background: #1d51e2;\n}\n.ddg-vpo-cancel:hover {\n    cursor: pointer;\n    background: #2f2f2f;\n}\n\n.ddg-vpo-remember {\n}\n.ddg-vpo-remember label {\n    display: flex;\n    align-items: center;\n    justify-content: center;\n    margin-top: 25px;\n    cursor: pointer;\n}\n.ddg-vpo-remember input {\n    margin-right: 6px;\n}\n';

  // src/features/duckplayer/components/ddg-video-overlay.js
  var DDGVideoOverlay = class extends HTMLElement {
    /**
     * @param {object} options
     * @param {import("../environment.js").Environment} options.environment
     * @param {import("../util").VideoParams} options.params
     * @param {import("../../duck-player.js").UISettings} options.ui
     * @param {VideoOverlay} options.manager
     */
    constructor({ environment, params, ui, manager }) {
      super();
      __publicField(this, "policy", createPolicy());
      if (!(manager instanceof VideoOverlay)) throw new Error("invalid arguments");
      this.environment = environment;
      this.ui = ui;
      this.params = params;
      this.manager = manager;
      const shadow = this.attachShadow({ mode: this.environment.isTestMode() ? "open" : "closed" });
      const style = document.createElement("style");
      style.innerText = video_overlay_default;
      const overlay = this.createOverlay();
      shadow.appendChild(overlay);
      shadow.appendChild(style);
    }
    /**
     * @returns {HTMLDivElement}
     */
    createOverlay() {
      const overlayCopy = overlayCopyVariants.default;
      const overlayElement = document.createElement("div");
      overlayElement.classList.add("ddg-video-player-overlay");
      const svgIcon = trustedUnsafe(dax_default);
      const safeString = html`
            <div class="ddg-vpo-bg"></div>
            <div class="ddg-vpo-content">
                <div class="ddg-eyeball">${svgIcon}</div>
                <div class="ddg-vpo-title">${overlayCopy.title}</div>
                <div class="ddg-vpo-text">${overlayCopy.subtitle}</div>
                <div class="ddg-vpo-buttons">
                    <button class="ddg-vpo-button ddg-vpo-cancel" type="button">${overlayCopy.buttonOptOut}</button>
                    <a class="ddg-vpo-button ddg-vpo-open" href="#">${overlayCopy.buttonOpen}</a>
                </div>
                <div class="ddg-vpo-remember">
                    <label for="remember"> <input id="remember" type="checkbox" name="ddg-remember" /> ${overlayCopy.rememberLabel} </label>
                </div>
            </div>
        `.toString();
      overlayElement.innerHTML = this.policy.createHTML(safeString);
      const href = this.params.toPrivatePlayerUrl();
      overlayElement.querySelector(".ddg-vpo-open")?.setAttribute("href", href);
      this.appendThumbnail(overlayElement, this.params.id);
      this.setupButtonsInsideOverlay(overlayElement, this.params);
      return overlayElement;
    }
    /**
     * @param {HTMLElement} overlayElement
     * @param {string} videoId
     */
    appendThumbnail(overlayElement, videoId) {
      const imageUrl = this.environment.getLargeThumbnailSrc(videoId);
      appendImageAsBackground(overlayElement, ".ddg-vpo-bg", imageUrl);
    }
    /**
     * @param {HTMLElement} containerElement
     * @param {import("../util").VideoParams} params
     */
    setupButtonsInsideOverlay(containerElement, params) {
      const cancelElement = containerElement.querySelector(".ddg-vpo-cancel");
      const watchInPlayer = containerElement.querySelector(".ddg-vpo-open");
      if (!cancelElement) return console.warn("Could not access .ddg-vpo-cancel");
      if (!watchInPlayer) return console.warn("Could not access .ddg-vpo-open");
      const optOutHandler = (e) => {
        if (e.isTrusted) {
          const remember = containerElement.querySelector('input[name="ddg-remember"]');
          if (!(remember instanceof HTMLInputElement)) throw new Error("cannot find our input");
          this.manager.userOptOut(remember.checked, params);
        }
      };
      const watchInPlayerHandler = (e) => {
        if (e.isTrusted) {
          e.preventDefault();
          const remember = containerElement.querySelector('input[name="ddg-remember"]');
          if (!(remember instanceof HTMLInputElement)) throw new Error("cannot find our input");
          this.manager.userOptIn(remember.checked, params);
        }
      };
      cancelElement.addEventListener("click", optOutHandler);
      watchInPlayer.addEventListener("click", watchInPlayerHandler);
    }
  };
  __publicField(DDGVideoOverlay, "CUSTOM_TAG_NAME", "ddg-video-overlay");

  // src/features/duckplayer/assets/mobile-video-overlay.css
  var mobile_video_overlay_default = '/* -- VIDEO PLAYER OVERLAY */\n:host {\n    position: absolute;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    color: white;\n    z-index: 10000;\n    --title-size: 16px;\n    --title-line-height: 20px;\n    --title-gap: 16px;\n    --button-gap: 6px;\n    --logo-size: 32px;\n    --logo-gap: 8px;\n    --gutter: 16px;\n\n}\n/* iphone 15 */\n@media screen and (min-width: 390px) {\n    :host {\n        --title-size: 20px;\n        --title-line-height: 25px;\n        --button-gap: 16px;\n        --logo-size: 40px;\n        --logo-gap: 12px;\n        --title-gap: 16px;\n    }\n}\n/* iphone 15 Pro Max */\n@media screen and (min-width: 430px) {\n    :host {\n        --title-size: 22px;\n        --title-gap: 24px;\n        --button-gap: 20px;\n        --logo-gap: 16px;\n    }\n}\n/* small landscape */\n@media screen and (min-width: 568px) {\n}\n/* large landscape */\n@media screen and (min-width: 844px) {\n    :host {\n        --title-gap: 30px;\n        --button-gap: 24px;\n        --logo-size: 48px;\n    }\n}\n\n\n:host * {\n    font-family: system, -apple-system, system-ui, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif, "Apple Color Emoji", "Segoe UI Emoji", "Segoe UI Symbol";\n}\n\n:root *, :root *:after, :root *:before {\n    box-sizing: border-box;\n}\n\n.ddg-video-player-overlay {\n    position: absolute;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    color: white;\n    z-index: 10000;\n    padding-left: var(--gutter);\n    padding-right: var(--gutter);\n\n    @media screen and (min-width: 568px) {\n        padding: 0;\n    }\n}\n\n.bg {\n    position: absolute;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    color: white;\n    background: rgba(0, 0, 0, 0.6);\n    text-align: center;\n}\n\n.bg:before {\n    content: " ";\n    position: absolute;\n    display: block;\n    width: 100%;\n    height: 100%;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    background:\n            linear-gradient(180deg, rgba(0, 0, 0, 1) 0%, rgba(0, 0, 0, 0.5) 40%, rgba(0, 0, 0, 0) 60%),\n            radial-gradient(circle at bottom, rgba(131, 58, 180, 0.8), rgba(253, 29, 29, 0.6), rgba(252, 176, 69, 0.4));\n}\n\n.bg:after {\n    content: " ";\n    position: absolute;\n    display: block;\n    width: 100%;\n    height: 100%;\n    top: 0;\n    left: 0;\n    right: 0;\n    bottom: 0;\n    background: rgba(0,0,0,0.7);\n    text-align: center;\n}\n\n.content {\n    height: 100%;\n    width: 100%;\n    margin: 0 auto;\n    overflow: hidden;\n    display: grid;\n    color: rgba(255, 255, 255, 0.96);\n    position: relative;\n    grid-column-gap: var(--logo-gap);\n    grid-template-columns: var(--logo-size) auto calc(12px + 16px);\n    grid-template-rows:\n            auto\n            var(--title-gap)\n            auto\n            var(--button-gap)\n            auto;\n    align-content: center;\n    justify-content: center;\n\n    @media screen and (min-width: 568px) {\n        grid-template-columns: var(--logo-size) auto auto;\n    }\n}\n\n.logo {\n    align-self: start;\n    grid-column: 1/2;\n    grid-row: 1/2;\n}\n\n.logo svg {\n    width: 100%;\n    height: 100%;\n}\n\n.arrow {\n    position: absolute;\n    top: 48px;\n    left: -18px;\n    color: white;\n    z-index: 0;\n}\n\n.title {\n    font-size: var(--title-size);\n    line-height: var(--title-line-height);\n    font-weight: 600;\n    grid-column: 2/3;\n    grid-row: 1/2;\n\n    @media screen and (min-width: 568px) {\n        grid-column: 2/4;\n        max-width: 428px;\n    }\n}\n\n.text {\n    display: none;\n}\n\n.info {\n    grid-column: 3/4;\n    grid-row: 1/2;\n    align-self: start;\n    padding-top: 3px;\n    justify-self: end;\n\n    @media screen and (min-width: 568px) {\n        grid-column: unset;\n        grid-row: unset;\n        position: absolute;\n        top: 12px;\n        right: 12px;\n    }\n    @media screen and (min-width: 844px) {\n        top: 24px;\n        right: 24px;\n    }\n}\n\n.buttons {\n    gap: 8px;\n    display: flex;\n    grid-column: 1/4;\n    grid-row: 3/4;\n\n    @media screen and (min-width: 568px) {\n        grid-column: 2/3;\n    }\n}\n\n.remember {\n    height: 40px;\n    border-radius: 8px;\n    display: flex;\n    gap: 16px;\n    align-items: center;\n    justify-content: space-between;\n    padding-left: 8px;\n    padding-right: 8px;\n    grid-column: 1/4;\n    grid-row: 5/6;\n\n    @media screen and (min-width: 568px) {\n        grid-column: 2/3;\n    }\n}\n\n.button {\n    margin: 0;\n    -webkit-appearance: none;\n    background: none;\n    box-shadow: none;\n    border: none;\n    display: flex;\n    align-items: center;\n    justify-content: center;\n    color: rgba(255, 255, 255, 1);\n    text-decoration: none;\n    line-height: 16px;\n    padding: 0 12px;\n    font-size: 15px;\n    font-weight: 600;\n    border-radius: 8px;\n}\n\n.button--info {\n    display: block;\n    padding: 0;\n    margin: 0;\n    width: 16px;\n    height: 16px;\n    @media screen and (min-width: 568px) {\n        width: 24px;\n        height: 24px;\n    }\n    @media screen and (min-width: 844px) {\n        width: 24px;\n        height: 24px;\n    }\n}\n.button--info svg {\n    display: block;\n    width: 100%;\n    height: 100%;\n}\n\n.button--info svg path {\n    fill: rgba(255, 255, 255, 0.84);\n}\n\n.cancel {\n    background: rgba(255, 255, 255, 0.3);\n    min-height: 40px;\n}\n\n.open {\n    background: #3969EF;\n    flex: 1;\n    text-align: center;\n    min-height: 40px;\n\n    @media screen and (min-width: 568px) {\n        flex: inherit;\n        padding-left: 24px;\n        padding-right: 24px;\n    }\n}\n\n.open:hover {\n}\n.cancel:hover {\n}\n\n.remember-label {\n    display: flex;\n    align-items: center;\n    flex: 1;\n}\n\n.remember-text {\n    display: block;\n    font-size: 13px;\n    font-weight: 400;\n}\n.remember-checkbox {\n    margin-left: auto;\n    display: flex;\n}\n\n.switch {\n    margin: 0;\n    padding: 0;\n    width: 52px;\n    height: 32px;\n    border: 0;\n    box-shadow: none;\n    background: rgba(136, 136, 136, 0.5);\n    border-radius: 32px;\n    position: relative;\n    transition: all .3s;\n}\n\n.switch:active .thumb {\n    scale: 1.15;\n}\n\n.thumb {\n    width: 20px;\n    height: 20px;\n    border-radius: 100%;\n    background: white;\n    position: absolute;\n    top: 4px;\n    left: 4px;\n    pointer-events: none;\n    transition: .2s left ease-in-out;\n}\n\n.switch[aria-checked="true"] {\n    background: rgba(57, 105, 239, 1)\n}\n\n.ios-switch {\n    width: 42px;\n    height: 24px;\n}\n\n.ios-switch .thumb {\n    top: 2px;\n    left: 2px;\n    width: 20px;\n    height: 20px;\n    box-shadow: 0 1px 4px 0 rgba(0, 0, 0, 0.25)\n}\n\n.ios-switch:active .thumb {\n    scale: 1;\n}\n\n.ios-switch[aria-checked="true"] .thumb {\n    left: calc(100% - 22px)\n}\n\n.android {}\n';

  // src/features/duckplayer/assets/info.svg
  var info_default = '<svg xmlns="http://www.w3.org/2000/svg" width="24" height="25" viewBox="0 0 24 25" fill="none">\n    <path d="M12.7248 5.96753C11.6093 5.96753 10.9312 6.86431 10.9312 7.69548C10.9312 8.70163 11.6968 9.02972 12.3748 9.02972C13.6216 9.02972 14.1465 8.08919 14.1465 7.32364C14.1465 6.36124 13.381 5.96753 12.7248 5.96753Z" fill="white" fill-opacity="0.84"/>\n    <path d="M13.3696 10.3183L10.6297 10.7613C10.5458 11.4244 10.4252 12.0951 10.3026 12.7763C10.0661 14.0912 9.82251 15.4455 9.82251 16.8607C9.82251 18.2659 10.6629 19.0328 11.9918 19.0328C13.5096 19.0328 13.7693 18.0801 13.8282 17.2171C12.57 17.3996 12.2936 16.8317 12.4992 15.495C12.7049 14.1584 13.3696 10.3183 13.3696 10.3183Z" fill="white" fill-opacity="0.84"/>\n    <path fill-rule="evenodd" clip-rule="evenodd" d="M12 0.5C5.37258 0.5 0 5.87258 0 12.5C0 19.1274 5.37258 24.5 12 24.5C18.6274 24.5 24 19.1274 24 12.5C24 5.87258 18.6274 0.5 12 0.5ZM2.25 12.5C2.25 7.11522 6.61522 2.75 12 2.75C17.3848 2.75 21.75 7.11522 21.75 12.5C21.75 17.8848 17.3848 22.25 12 22.25C6.61522 22.25 2.25 17.8848 2.25 12.5Z" fill="white" fill-opacity="0.84"/>\n</svg>\n';

  // src/features/duckplayer/components/ddg-video-overlay-mobile.js
  var _DDGVideoOverlayMobile = class _DDGVideoOverlayMobile extends HTMLElement {
    constructor() {
      super(...arguments);
      __publicField(this, "policy", createPolicy());
      /** @type {boolean} */
      __publicField(this, "testMode", false);
      /** @type {Text | null} */
      __publicField(this, "text", null);
    }
    connectedCallback() {
      this.createMarkupAndStyles();
    }
    createMarkupAndStyles() {
      const shadow = this.attachShadow({ mode: this.testMode ? "open" : "closed" });
      const style = document.createElement("style");
      style.innerText = mobile_video_overlay_default;
      const overlayElement = document.createElement("div");
      const content = this.mobileHtml();
      overlayElement.innerHTML = this.policy.createHTML(content);
      shadow.append(style, overlayElement);
      this.setupEventHandlers(overlayElement);
    }
    /**
     * @returns {string}
     */
    mobileHtml() {
      if (!this.text) {
        console.warn("missing `text`. Please assign before rendering");
        return "";
      }
      const svgIcon = trustedUnsafe(dax_default);
      const infoIcon = trustedUnsafe(info_default);
      return html`
            <div class="ddg-video-player-overlay">
                <div class="bg ddg-vpo-bg"></div>
                <div class="content ios">
                    <div class="logo">${svgIcon}</div>
                    <div class="title">${this.text.title}</div>
                    <div class="info">
                        <button class="button button--info" type="button" aria-label="Open Information Modal">${infoIcon}</button>
                    </div>
                    <div class="text">${this.text.subtitle}</div>
                    <div class="buttons">
                        <button class="button cancel ddg-vpo-cancel" type="button">${this.text.buttonOptOut}</button>
                        <a class="button open ddg-vpo-open" href="#">${this.text.buttonOpen}</a>
                    </div>
                    <div class="remember">
                        <div class="remember-label">
                            <span class="remember-text"> ${this.text.rememberLabel} </span>
                            <span class="remember-checkbox">
                                <input id="remember" type="checkbox" name="ddg-remember" hidden />
                                <button role="switch" aria-checked="false" class="switch ios-switch">
                                    <span class="thumb"></span>
                                </button>
                            </span>
                        </div>
                    </div>
                </div>
            </div>
        `.toString();
    }
    /**
     * @param {HTMLElement} containerElement
     */
    setupEventHandlers(containerElement) {
      const switchElem = containerElement.querySelector("[role=switch]");
      const infoButton = containerElement.querySelector(".button--info");
      const remember = containerElement.querySelector('input[name="ddg-remember"]');
      const cancelElement = containerElement.querySelector(".ddg-vpo-cancel");
      const watchInPlayer = containerElement.querySelector(".ddg-vpo-open");
      if (!infoButton || !cancelElement || !watchInPlayer || !switchElem || !(remember instanceof HTMLInputElement)) {
        return console.warn("missing elements");
      }
      infoButton.addEventListener("click", () => {
        this.dispatchEvent(new Event(_DDGVideoOverlayMobile.OPEN_INFO));
      });
      switchElem.addEventListener("pointerdown", () => {
        const current = switchElem.getAttribute("aria-checked");
        if (current === "false") {
          switchElem.setAttribute("aria-checked", "true");
          remember.checked = true;
        } else {
          switchElem.setAttribute("aria-checked", "false");
          remember.checked = false;
        }
      });
      cancelElement.addEventListener("click", (e) => {
        if (!e.isTrusted) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        this.dispatchEvent(new CustomEvent(_DDGVideoOverlayMobile.OPT_OUT, { detail: { remember: remember.checked } }));
      });
      watchInPlayer.addEventListener("click", (e) => {
        if (!e.isTrusted) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        this.dispatchEvent(new CustomEvent(_DDGVideoOverlayMobile.OPT_IN, { detail: { remember: remember.checked } }));
      });
    }
  };
  __publicField(_DDGVideoOverlayMobile, "CUSTOM_TAG_NAME", "ddg-video-overlay-mobile");
  __publicField(_DDGVideoOverlayMobile, "OPEN_INFO", "open-info");
  __publicField(_DDGVideoOverlayMobile, "OPT_IN", "opt-in");
  __publicField(_DDGVideoOverlayMobile, "OPT_OUT", "opt-out");
  var DDGVideoOverlayMobile = _DDGVideoOverlayMobile;

  // src/features/duckplayer/assets/mobile-video-thumbnail-overlay.css
  var mobile_video_thumbnail_overlay_default = `/* -- VIDEO PLAYER OVERLAY */
:host {
    position: absolute;
    top: 0;
    left: 0;
    bottom: 0;
    right: 0;
    z-index: 10000;
    --title-size: 16px;
    --title-line-height: 20px;
    --title-gap: 16px;
    --button-gap: 6px;
    --logo-size: 32px;
    --logo-gap: 8px;
    --gutter: 16px;
}
/* iphone 15 */
@media screen and (min-width: 390px) {
    :host {
        --title-size: 20px;
        --title-line-height: 25px;
        --button-gap: 16px;
        --logo-size: 40px;
        --logo-gap: 12px;
        --title-gap: 16px;
    }
}
/* iphone 15 Pro Max */
@media screen and (min-width: 430px) {
    :host {
        --title-size: 22px;
        --title-gap: 24px;
        --button-gap: 20px;
        --logo-gap: 16px;
    }
}
/* small landscape */
@media screen and (min-width: 568px) {
}
/* large landscape */
@media screen and (min-width: 844px) {
    :host {
        --title-gap: 30px;
        --button-gap: 24px;
        --logo-size: 48px;
    }
}


:host * {
    font-family: system, -apple-system, system-ui, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif, "Apple Color Emoji", "Segoe UI Emoji", "Segoe UI Symbol";
}

:root *, :root *:after, :root *:before {
    box-sizing: border-box;
}

.ddg-video-player-overlay {
    width: 100%;
    height: 100%;
    padding-left: var(--gutter);
    padding-right: var(--gutter);

    @media screen and (min-width: 568px) {
        padding: 0;
    }
}

.bg {
    position: absolute;
    top: 0;
    left: 0;
    right: 0;
    bottom: 0;
    color: white;
    background: rgba(0, 0, 0, 0.6);
    background-position: center;
    text-align: center;
}

.logo {
    content: " ";
    position: absolute;
    display: block;
    width: 100%;
    height: 100%;
    top: 0;
    left: 0;
    right: 0;
    bottom: 0;
    background-color: transparent;
    background-image: url('data:image/svg+xml,<svg width="90" height="64" viewBox="0 0 90 64" fill="none" xmlns="http://www.w3.org/2000/svg"><path fill-rule="evenodd" clip-rule="evenodd" d="M88.119 9.88293C87.0841 6.01134 84.0348 2.96133 80.1625 1.92639C73.1438 0.0461578 44.9996 0.0461578 44.9996 0.0461578C44.9996 0.0461578 16.8562 0.0461578 9.83751 1.92639C5.96518 2.96133 2.91592 6.01134 1.88097 9.88293C0 16.9023 0 31.5456 0 31.5456C0 31.5456 0 46.1896 1.88097 53.2083C2.91592 57.0799 5.96518 60.1306 9.83751 61.1648C16.8562 63.0458 44.9996 63.0458 44.9996 63.0458C44.9996 63.0458 73.1438 63.0458 80.1625 61.1648C84.0348 60.1306 87.0841 57.0799 88.119 53.2083C90 46.1896 90 31.5456 90 31.5456C90 31.5456 90 16.9023 88.119 9.88293Z" fill="%23FF0000"/><path fill-rule="evenodd" clip-rule="evenodd" d="M36.8184 45.3313L60.2688 31.792L36.8184 18.2512V45.3313Z" fill="%23FFFFFE"/></svg>');
    background-size: 90px 64px;
    background-position: center center;
    background-repeat: no-repeat;
}

/* -- BUFFERING SPINNER, reproducing YouTube's Material "linspin" so it reads as the player's own */
.ddg-vpo-spinner {
    --ddg-vpo-spinner-size: 48px;
    --ddg-vpo-spinner-border: 4px;
    --ddg-vpo-spinner-color: #dddddd;
    display: none;
    position: absolute;
    top: 50%;
    left: 50%;
    width: var(--ddg-vpo-spinner-size);
    height: var(--ddg-vpo-spinner-size);
    margin: calc(var(--ddg-vpo-spinner-size) / -2) 0 0 calc(var(--ddg-vpo-spinner-size) / -2);
    pointer-events: none;
}
@media screen and (min-width: 430px) {
    .ddg-vpo-spinner {
        --ddg-vpo-spinner-size: 64px;
        --ddg-vpo-spinner-border: 6px;
    }
}

.ddg-video-player-overlay.loading .logo {
    display: none;
}
.ddg-video-player-overlay.loading.spinning .ddg-vpo-spinner {
    display: block;
}

.ddg-vpo-spinner__container {
    position: absolute;
    width: 100%;
    height: 100%;
    animation: ddg-vpo-linspin 1.5682s linear infinite;
}

.ddg-vpo-spinner__rotator {
    position: absolute;
    width: 100%;
    height: 100%;
    animation: ddg-vpo-easespin 5.332s cubic-bezier(0.4, 0, 0.2, 1) infinite both;
}

.ddg-vpo-spinner__left,
.ddg-vpo-spinner__right {
    position: absolute;
    inset: 0;
    overflow: hidden;
}
.ddg-vpo-spinner__left {
    right: 49%;
}
.ddg-vpo-spinner__right {
    left: 49%;
}

.ddg-vpo-spinner__circle {
    box-sizing: border-box;
    position: absolute;
    width: 200%;
    height: 100%;
    border-style: solid;
    border-width: var(--ddg-vpo-spinner-border);
    border-color: var(--ddg-vpo-spinner-color) var(--ddg-vpo-spinner-color) transparent;
    border-radius: 50%;
}
.ddg-vpo-spinner__left .ddg-vpo-spinner__circle {
    left: 0;
    right: -100%;
    border-right-color: transparent;
    animation: ddg-vpo-left-spin 1.333s cubic-bezier(0.4, 0, 0.2, 1) infinite both;
}
.ddg-vpo-spinner__right .ddg-vpo-spinner__circle {
    left: -100%;
    right: 0;
    border-left-color: transparent;
    animation: ddg-vpo-right-spin 1.333s cubic-bezier(0.4, 0, 0.2, 1) infinite both;
}

@keyframes ddg-vpo-linspin {
    to {
        transform: rotate(360deg);
    }
}
@keyframes ddg-vpo-easespin {
    12.5% {
        transform: rotate(135deg);
    }
    25% {
        transform: rotate(270deg);
    }
    37.5% {
        transform: rotate(405deg);
    }
    50% {
        transform: rotate(540deg);
    }
    62.5% {
        transform: rotate(675deg);
    }
    75% {
        transform: rotate(810deg);
    }
    87.5% {
        transform: rotate(945deg);
    }
    100% {
        transform: rotate(1080deg);
    }
}
@keyframes ddg-vpo-left-spin {
    0% {
        transform: rotate(130deg);
    }
    50% {
        transform: rotate(-5deg);
    }
    100% {
        transform: rotate(130deg);
    }
}
@keyframes ddg-vpo-right-spin {
    0% {
        transform: rotate(-130deg);
    }
    50% {
        transform: rotate(5deg);
    }
    100% {
        transform: rotate(-130deg);
    }
}

/* Reduced motion: drop the multi-phase arc sweep for a single gentle rotation */
@media (prefers-reduced-motion: reduce) {
    .ddg-vpo-spinner__container {
        animation-duration: 1.4s;
    }
    .ddg-vpo-spinner__rotator {
        animation: none;
    }
    .ddg-vpo-spinner__left .ddg-vpo-spinner__circle {
        animation: none;
        transform: rotate(130deg);
    }
    .ddg-vpo-spinner__right .ddg-vpo-spinner__circle {
        animation: none;
        transform: rotate(-130deg);
    }
}
`;

  // src/features/duckplayer/components/ddg-video-thumbnail-overlay-mobile.js
  var DDGVideoThumbnailOverlay = class extends HTMLElement {
    constructor() {
      super(...arguments);
      __publicField(this, "policy", createPolicy());
      /** @type {boolean} */
      __publicField(this, "testMode", false);
      /** @type {AbortController | null} */
      __publicField(this, "posterLoad", null);
    }
    get overlay() {
      return this.container?.querySelector(".ddg-video-player-overlay");
    }
    connectedCallback() {
      this.createMarkupAndStyles();
    }
    disconnectedCallback() {
      this.posterLoad?.abort();
    }
    createMarkupAndStyles() {
      const shadow = this.attachShadow({ mode: this.testMode ? "open" : "closed" });
      const style = document.createElement("style");
      style.innerText = mobile_video_thumbnail_overlay_default;
      const container = document.createElement("div");
      const content = this.mobileHtml();
      container.innerHTML = this.policy.createHTML(content);
      shadow.append(style, container);
      this.container = container;
    }
    /**
     * @returns {string}
     */
    mobileHtml() {
      return html`
            <div class="ddg-video-player-overlay">
                <div class="bg ddg-vpo-bg"></div>
                <div class="logo"></div>
                <div class="ddg-vpo-spinner" aria-hidden="true">
                    <div class="ddg-vpo-spinner__container">
                        <div class="ddg-vpo-spinner__rotator">
                            <div class="ddg-vpo-spinner__left"><div class="ddg-vpo-spinner__circle"></div></div>
                            <div class="ddg-vpo-spinner__right"><div class="ddg-vpo-spinner__circle"></div></div>
                        </div>
                    </div>
                </div>
            </div>
        `.toString();
    }
    /**
     * Enter the buffering hold: drop the play logo, since Duck Player has been
     * declined and the overlay is now only standing in for the player's own startup.
     */
    showLoadingState() {
      this.overlay?.classList.add("loading");
    }
    showSpinner() {
      this.overlay?.classList.add("spinning");
    }
    /**
     * Withdraw the spinner but keep the poster, so a video that never arrives settles on
     * a still frame instead of the black frame the hold exists to cover.
     */
    hideSpinner() {
      this.overlay?.classList.remove("spinning");
    }
    /**
     * Paint a poster behind the spinner, cancelling the walk if the overlay goes away first.
     * @param {PosterCandidate[]} candidates
     */
    setPosterCandidates(candidates) {
      const bg = this.container?.querySelector(".ddg-vpo-bg");
      if (!(bg instanceof HTMLElement)) return;
      const controller = new AbortController();
      this.posterLoad = controller;
      void paintFirstUsablePoster(
        bg,
        candidates.map(({ url, source }) => ({ url, verify: source === "ytimg" })),
        { signal: controller.signal }
      );
    }
  };
  __publicField(DDGVideoThumbnailOverlay, "CUSTOM_TAG_NAME", "ddg-video-thumbnail-overlay-mobile");

  // src/features/duckplayer/assets/mobile-video-drawer.css
  var mobile_video_drawer_default = '/* -- VIDEO PLAYER OVERLAY */\n:host {\n    position: absolute;\n    bottom: 0;\n    right: 0;\n    left: 0;\n    top: 0;\n    z-index: 10010;\n    --title-size: 16px;\n    --title-line-height: 20px;\n    --title-gap: 16px;\n    --button-gap: 6px;\n    --logo-size: 32px;\n    --logo-gap: 8px;\n    --gutter: 16px;\n}\n/* iphone 15 */\n@media screen and (min-width: 390px) {\n    :host {\n        --title-size: 20px;\n        --title-line-height: 25px;\n        --button-gap: 16px;\n        --logo-size: 40px;\n        --logo-gap: 12px;\n        --title-gap: 16px;\n    }\n}\n/* iphone 15 Pro Max */\n@media screen and (min-width: 430px) {\n    :host {\n        --title-size: 22px;\n        --title-gap: 24px;\n        --button-gap: 20px;\n        --logo-gap: 16px;\n    }\n}\n/* small landscape */\n@media screen and (min-width: 568px) {\n}\n/* large landscape */\n@media screen and (min-width: 844px) {\n    :host {\n        --title-gap: 30px;\n        --button-gap: 24px;\n        --logo-size: 48px;\n    }\n}\n\n\n:host * {\n    font-family: system, -apple-system, system-ui, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif, "Apple Color Emoji", "Segoe UI Emoji", "Segoe UI Symbol";\n}\n\n:root *, :root *:after, :root *:before {\n    box-sizing: border-box;\n}\n\n.ddg-mobile-drawer-overlay {\n    --overlay-background: rgba(0, 0, 0, 0.6);\n    --drawer-background: #fafafa;\n    --drawer-color: rgba(0, 0, 0, 0.84);\n    --button-background: rgba(0, 0, 0, 0.06);\n    --button-color: rgba(0, 0, 0, 0.84);\n    --button-accent-background: #3969ef;\n    --button-accent-color: #fff;\n    --switch-off-background: #888;\n    --switch-on-background: #3969ef;\n    --switch-thumb-background: #fff;\n    --info-color: #000;\n\n    --drawer-padding-block: 24px;\n    --drawer-padding-inline: 16px;\n    --drawer-buffer: 48px;\n\n    height: 100%;\n    position: absolute;\n    width: 100%;\n}\n\n@media (prefers-color-scheme: dark) {\n    .ddg-mobile-drawer-overlay {\n        --drawer-background: #333;\n        --drawer-color: rgba(255, 255, 255, 0.84);\n        --button-background: rgba(255, 255, 255, 0.18);\n        --button-color: #fff;\n        --button-accent-background: #7295f6;\n        --button-accent-color: rgba(0, 0, 0, 0.84);\n        --switch-off-background: #888;\n        --switch-on-background: #7295f6;\n        --switch-thumb-background: #fff;\n        --info-color: rgba(255, 255, 255, 0.84);\n    }\n}\n\n.ddg-mobile-drawer-background {\n    background: var(--overlay-background);\n    bottom: 0;\n    left: 0;\n    opacity: 0;\n    position: fixed;\n    right: 0;\n    top: 0;\n}\n\n.ddg-mobile-drawer {\n    background: var(--drawer-background);\n    border-top-left-radius: 10px;\n    border-top-right-radius: 10px;\n    bottom: -100vh;\n    box-shadow: 0px -4px 12px 0px rgba(0, 0, 0, 0.10), 0px -20px 40px 0px rgba(0, 0, 0, 0.08);\n    box-sizing: border-box;\n    color: var(--drawer-color);\n    display: flex;\n    flex-direction: column;\n    gap: 12px;\n    left: 0;\n    position: fixed;\n    width: 100%;\n\n    /* Apply safe-area padding as fallback in case media query below gets removed in the future */\n    padding-top: var(--drawer-padding-block);\n    padding-right: calc(var(--drawer-padding-inline) + env(safe-area-inset-right));\n    padding-bottom: calc(var(--drawer-padding-block) + var(--drawer-buffer));\n    padding-left: calc(var(--drawer-padding-inline) + env(safe-area-inset-left));\n}\n\n/* Apply a blanket 18% inline padding on viewports wider than 700px */\n@media screen and (min-width: 700px) {\n    .ddg-mobile-drawer {\n        padding-left: 18%;\n        padding-right: 18%;\n    }\n}\n\n/* ANIMATIONS */\n\n.animateIn .ddg-mobile-drawer-background {\n    animation: fade-in 300ms ease-out 100ms 1 both;\n}\n\n.animateOut .ddg-mobile-drawer-background {\n    animation: fade-out 300ms ease-out 10ms 1 both;\n}\n\n.animateIn .ddg-mobile-drawer {\n    animation: slide-in 300ms cubic-bezier(0.34, 1.3, 0.64, 1) 100ms 1 both;\n}\n\n.animateOut .ddg-mobile-drawer {\n    animation: slide-out 300ms cubic-bezier(0.36, 0, 0.66, -0.3) 100ms 1 both;\n}\n\n@media (prefers-reduced-motion) {\n    .animateIn *,\n    .animateOut * {\n        animation-duration: 0s !important;\n    }\n}\n\n@keyframes fade-in {\n    0% {\n        opacity: 0;\n    }\n\n    100% {\n        opacity: 1;\n    }\n}\n\n@keyframes fade-out {\n    0% {\n        opacity: 1;\n    }\n\n    100% {\n        opacity: 0;\n    }\n}\n\n@keyframes slide-in {\n    0% {\n        bottom: -100vh;\n    }\n\n    100% {\n        bottom: calc(-1 * var(--drawer-buffer));\n    }\n}\n\n@keyframes slide-out {\n    0% {\n        bottom: calc(-1 * var(--drawer-buffer));\n    }\n\n    100% {\n        bottom: -100vh;\n    }\n}\n\n.heading {\n    align-items: center;\n    display: flex;\n    gap: 12px;\n    margin-bottom: 4px;\n}\n\n.logo {\n    flex: 0 0 32px;\n    height: 32px;\n    width: 32px;\n}\n\n.title {\n    flex: 1 1 auto;\n    font-size: 19px;\n    font-weight: 700;\n    line-height: calc(24 / 19);\n}\n\n.info {\n    align-self: start;\n    flex: 0 0 16px;\n    height: 32px;\n    position: relative;\n    width: 16px;\n}\n\n/* BUTTONS */\n\n.buttons {\n    gap: 8px;\n    display: flex;\n}\n\n.button {\n    flex: 1 1 50%;\n    margin: 0;\n    appearance: none;\n    background: none;\n    box-shadow: none;\n    border: none;\n    display: flex;\n    align-items: center;\n    justify-content: center;\n    background: var(--button-background);\n    color: var(--button-color);\n    text-decoration: none;\n    line-height: 20px;\n    padding: 12px 16px;\n    font-size: 15px;\n    font-weight: 600;\n    border-radius: 8px;\n}\n\n.info-button {\n    appearance: none;\n    background: none;\n    border: 0;\n    height: 40px;\n    margin: 0;\n    padding: 12px;\n    position: absolute;\n    right: calc(-1 * var(--drawer-padding-inline));\n    top: calc(-1 * var(--drawer-padding-block));\n    width: 40px;\n}\n\n.info-button svg {\n    display: block;\n    width: 16px;\n    height: 16px;\n}\n\n.info-button svg path {\n    fill: var(--info-color);\n}\n\n.open {\n    background: var(--button-accent-background);\n    color: var(--button-accent-color);\n    text-align: center;\n    width: 100%;\n\n    @media screen and (min-width: 568px) {\n        flex: inherit;\n        padding-left: 24px;\n        padding-right: 24px;\n    }\n}\n\n/* REMEMBER ME */\n\n.remember {\n    height: 40px;\n    display: flex;\n    gap: 16px;\n    align-items: center;\n    justify-content: space-between;\n    padding: 0 8px;\n}\n\n.remember-label {\n    display: flex;\n    align-items: center;\n    flex: 1;\n}\n\n.remember-text {\n    display: block;\n    font-size: 14px;\n    font-weight: 700;\n    line-height: calc(18 / 14);\n}\n.remember-checkbox {\n    margin-left: auto;\n    display: flex;\n}\n\n/* SWITCH */\n\n.switch {\n    margin: 0;\n    padding: 0;\n    width: 52px;\n    height: 32px;\n    border: 0;\n    box-shadow: none;\n    background: var(--switch-off-background);\n    border-radius: 32px;\n    position: relative;\n    transition: all .3s;\n}\n\n.switch:active .thumb {\n    scale: 1.15;\n}\n\n.thumb {\n    width: 24px;\n    height: 24px;\n    border-radius: 100%;\n    background: var(--switch-thumb-background);\n    position: absolute;\n    top: 4px;\n    left: 4px;\n    pointer-events: none;\n    transition: .2s left ease-in-out;\n}\n\n.switch[aria-checked="true"] .thumb {\n    left: calc(100% - 32px + 4px);\n}\n.switch[aria-checked="true"] {\n    background: var(--switch-on-background);\n}\n\n.ios-switch {\n    width: 51px;\n    height: 31px;\n}\n\n.ios-switch .thumb {\n    top: 2px;\n    left: 2px;\n    width: 27px;\n    height: 27px;\n    box-shadow: 0 1px 4px 0 rgba(0, 0, 0, 0.25);\n}\n\n.ios-switch:active .thumb {\n    scale: 1;\n}\n\n.ios-switch[aria-checked="true"] .thumb {\n    left: calc(100% - 32px + 3px);\n}\n';

  // src/features/duckplayer/assets/info-solid.svg
  var info_solid_default = '<svg fill="none" viewBox="0 0 16 16" xmlns="http://www.w3.org/2000/svg">\n  <g clip-path="url(#Info-Solid-16_svg__a)">\n    <path fill="#000" fill-rule="evenodd" d="M16 8A8 8 0 1 1 0 8a8 8 0 0 1 16 0M8.483 3.645c-.743 0-1.196.598-1.196 1.152 0 .67.51.89.963.89.831 0 1.181-.628 1.181-1.138 0-.642-.51-.904-.948-.904m.43 2.9-1.827.296c-.055.442-.136.89-.218 1.343-.157.877-.32 1.78-.32 2.723 0 .937.56 1.448 1.447 1.448 1.011 0 1.185-.635 1.224-1.21-.839.121-1.023-.257-.886-1.148s.58-3.451.58-3.451Z" clip-rule="evenodd"/>\n  </g>\n  <defs>\n    <clipPath id="Info-Solid-16_svg__a">\n      <path fill="#fff" d="M0 0h16v16H0z"/>\n    </clipPath>\n  </defs>\n</svg>\n';

  // src/features/duckplayer/components/ddg-video-drawer-mobile.js
  var _DDGVideoDrawerMobile = class _DDGVideoDrawerMobile extends HTMLElement {
    constructor() {
      super(...arguments);
      __publicField(this, "policy", createPolicy());
      /** @type {boolean} */
      __publicField(this, "testMode", false);
      /** @type {Text | null} */
      __publicField(this, "text", null);
      /** @type {HTMLElement | null} */
      __publicField(this, "container");
      /** @type {HTMLElement | null} */
      __publicField(this, "drawer");
      /** @type {HTMLElement | null} */
      __publicField(this, "overlay");
      /** @type {'idle'|'animating'} */
      __publicField(this, "animationState", "idle");
    }
    connectedCallback() {
      this.createMarkupAndStyles();
    }
    createMarkupAndStyles() {
      const shadow = this.attachShadow({ mode: this.testMode ? "open" : "closed" });
      const style = document.createElement("style");
      style.innerText = mobile_video_drawer_default;
      const overlayElement = document.createElement("div");
      const content = this.mobileHtml();
      overlayElement.innerHTML = this.policy.createHTML(content);
      shadow.append(style, overlayElement);
      this.setupEventHandlers(overlayElement);
      this.animateOverlay("in");
    }
    /**
     * @returns {string}
     */
    mobileHtml() {
      if (!this.text) {
        console.warn("missing `text`. Please assign before rendering");
        return "";
      }
      const svgIcon = trustedUnsafe(dax_default);
      const infoIcon = trustedUnsafe(info_solid_default);
      return html`
            <div class="ddg-mobile-drawer-overlay">
                <div class="ddg-mobile-drawer-background"></div>
                <div class="ddg-mobile-drawer">
                    <div class="heading">
                        <div class="logo">${svgIcon}</div>
                        <div class="title">${this.text.title}</div>
                        <div class="info">
                            <button class="info-button" type="button" aria-label="Open Information Modal">${infoIcon}</button>
                        </div>
                    </div>
                    <div class="buttons">
                        <button class="button cancel ddg-vpo-cancel" type="button">${this.text.buttonOptOut}</button>
                        <a class="button open ddg-vpo-open" href="#">${this.text.buttonOpen}</a>
                    </div>
                    <div class="remember">
                        <div class="remember-label">
                            <span class="remember-text"> ${this.text.rememberLabel} </span>
                            <span class="remember-checkbox">
                                <input id="remember" type="checkbox" name="ddg-remember" hidden />
                                <button role="switch" aria-checked="false" class="switch ios-switch">
                                    <span class="thumb"></span>
                                </button>
                            </span>
                        </div>
                    </div>
                </div>
            </div>
        `.toString();
    }
    /**
     *
     * @param {'in'|'out'} direction
     */
    animateOverlay(direction) {
      if (!this.overlay) return;
      this.animationState = "animating";
      switch (direction) {
        case "in":
          this.overlay.classList.remove("animateOut");
          this.overlay.classList.add("animateIn");
          break;
        case "out":
          this.overlay.classList.remove("animateIn");
          this.overlay.classList.add("animateOut");
          break;
      }
    }
    /**
     * @param {() => void} callback
     */
    onAnimationEnd(callback) {
      if (this.animationState !== "animating") callback();
      this.overlay?.addEventListener(
        "animationend",
        () => {
          callback();
        },
        { once: true }
      );
    }
    /**
     * @param {HTMLElement} [container]
     * @returns
     */
    setupEventHandlers(container) {
      if (!container) {
        console.warn("Error setting up drawer component");
        return;
      }
      const switchElem = container.querySelector("[role=switch]");
      const infoButton = container.querySelector(".info-button");
      const remember = container.querySelector('input[name="ddg-remember"]');
      const cancelElement = container.querySelector(".ddg-vpo-cancel");
      const watchInPlayer = container.querySelector(".ddg-vpo-open");
      const background = container.querySelector(".ddg-mobile-drawer-background");
      const overlay = container.querySelector(".ddg-mobile-drawer-overlay");
      const drawer = container.querySelector(".ddg-mobile-drawer");
      if (!cancelElement || !watchInPlayer || !switchElem || !infoButton || !background || !overlay || !drawer || !(remember instanceof HTMLInputElement)) {
        return console.warn("missing elements");
      }
      this.container = container;
      this.overlay = /** @type {HTMLElement} */
      overlay;
      this.drawer = /** @type {HTMLElement} */
      drawer;
      infoButton.addEventListener("click", () => {
        this.dispatchEvent(new Event(_DDGVideoDrawerMobile.OPEN_INFO));
      });
      switchElem.addEventListener("pointerdown", () => {
        const current = switchElem.getAttribute("aria-checked");
        if (current === "false") {
          switchElem.setAttribute("aria-checked", "true");
          remember.checked = true;
        } else {
          switchElem.setAttribute("aria-checked", "false");
          remember.checked = false;
        }
      });
      cancelElement.addEventListener("click", (e) => {
        if (!e.isTrusted) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        this.animateOverlay("out");
        this.dispatchEvent(new CustomEvent(_DDGVideoDrawerMobile.OPT_OUT, { detail: { remember: remember.checked } }));
      });
      background.addEventListener("click", (e) => {
        if (!e.isTrusted || e.target !== background) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        this.animateOverlay("out");
        const mouseEvent = (
          /** @type {MouseEvent} */
          e
        );
        let eventName = _DDGVideoDrawerMobile.DISMISS;
        for (const element of document.elementsFromPoint(mouseEvent.clientX, mouseEvent.clientY)) {
          if (element.tagName === DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME.toUpperCase()) {
            eventName = _DDGVideoDrawerMobile.THUMBNAIL_CLICK;
            break;
          }
        }
        this.dispatchEvent(new CustomEvent(eventName));
      });
      watchInPlayer.addEventListener("click", (e) => {
        if (!e.isTrusted) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        this.dispatchEvent(new CustomEvent(_DDGVideoDrawerMobile.OPT_IN, { detail: { remember: remember.checked } }));
      });
      overlay.addEventListener("animationend", () => {
        this.animationState = "idle";
      });
    }
  };
  __publicField(_DDGVideoDrawerMobile, "CUSTOM_TAG_NAME", "ddg-video-drawer-mobile");
  __publicField(_DDGVideoDrawerMobile, "OPEN_INFO", "open-info");
  __publicField(_DDGVideoDrawerMobile, "OPT_IN", "opt-in");
  __publicField(_DDGVideoDrawerMobile, "OPT_OUT", "opt-out");
  __publicField(_DDGVideoDrawerMobile, "DISMISS", "dismiss");
  __publicField(_DDGVideoDrawerMobile, "THUMBNAIL_CLICK", "thumbnail-click");
  __publicField(_DDGVideoDrawerMobile, "DID_EXIT", "did-exit");
  var DDGVideoDrawerMobile = _DDGVideoDrawerMobile;

  // src/features/duckplayer/buffering-hold.js
  var MEDIA_EVENTS = ["playing", "timeupdate", "error"];
  var DEFAULT_SPINNER_DELAY_MS = 500;
  var DEFAULT_SPINNER_TIMEOUT_MS = 6e4;
  function holdUntilFirstFrame({ container, video, overlay, timings, onReport }) {
    const { spinnerDelayMs = DEFAULT_SPINNER_DELAY_MS, spinnerTimeoutMs = DEFAULT_SPINNER_TIMEOUT_MS } = timings;
    const startedAt = performance.now();
    let stopped = false;
    let timedOut = false;
    const spinnerDelayTimer = setTimeout(() => overlay.showSpinner(), spinnerDelayMs);
    const spinnerTimeoutTimer = setTimeout(() => {
      timedOut = true;
      overlay.hideSpinner();
    }, spinnerTimeoutMs);
    const onMediaEvent = (e) => {
      const el = e.target;
      if (!(el instanceof HTMLVideoElement)) return;
      if (e.type === "error") return stop("error");
      if (el.currentTime > 0 && !el.paused) stop("frame");
    };
    const stop = (reason) => {
      if (stopped) return;
      stopped = true;
      clearTimeout(spinnerDelayTimer);
      clearTimeout(spinnerTimeoutTimer);
      for (const type of MEDIA_EVENTS) {
        container.removeEventListener(type, onMediaEvent, { capture: true });
      }
      overlay.remove();
      onReport(reason, performance.now() - startedAt, timedOut);
    };
    for (const type of MEDIA_EVENTS) {
      container.addEventListener(type, onMediaEvent, { capture: true });
    }
    if (typeof video.requestVideoFrameCallback === "function") {
      video.requestVideoFrameCallback(() => {
        if (video.isConnected) stop("frame");
      });
    }
    overlay.addEventListener("pointerdown", (e) => e.stopPropagation());
    overlay.addEventListener("click", (e) => {
      e.stopPropagation();
      if (timedOut) stop("tap_after_timeout");
    });
    return { stop };
  }

  // src/features/duckplayer/video-overlay.js
  var OVERLAY_SELECTOR = [
    DDGVideoOverlayMobile.CUSTOM_TAG_NAME,
    DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME,
    DDGVideoDrawerMobile.CUSTOM_TAG_NAME
  ].join(", ");
  var VideoOverlay = class {
    /**
     * @param {object} options
     * @param {import("../duck-player.js").UserValues} options.userValues
     * @param {import("../duck-player.js").OverlaysFeatureSettings} options.settings
     * @param {import("./environment.js").Environment} options.environment
     * @param {import("./overlay-messages.js").DuckPlayerOverlayMessages} options.messages
     * @param {import("../duck-player.js").UISettings} options.ui
     */
    constructor({ userValues, settings, environment, messages, ui }) {
      __publicField(this, "sideEffects", new SideEffects());
      /** @type {string | null} */
      __publicField(this, "lastVideoId", null);
      /** @type {boolean} */
      __publicField(this, "didAllowFirstVideo", false);
      /** @type {'classic' | 'drawer' | null} */
      __publicField(this, "appendedMobileVariant", null);
      this.userValues = userValues;
      this.settings = settings;
      this.environment = environment;
      this.messages = messages;
      this.ui = ui;
    }
    /**
     * @param {'page-load' | 'preferences-changed' | 'href-changed'} trigger
     */
    init(trigger) {
      if (trigger === "page-load") {
        this.handleFirstPageLoad();
      } else if (trigger === "preferences-changed") {
        this.watchForVideoBeingAdded({ via: "user notification", ignoreCache: true });
      } else if (trigger === "href-changed") {
        this.watchForVideoBeingAdded({ via: "href changed" });
      }
    }
    /**
     * Special handling of a first-page, an attempt to load our overlay as quickly as possible
     */
    handleFirstPageLoad() {
      if ("disabled" in this.userValues.privatePlayerMode) return;
      const validParams = VideoParams.forWatchPage(this.environment.getPlayerPageHref());
      if (!validParams) return;
      this.sideEffects.add("add css to head", () => {
        const style = document.createElement("style");
        style.innerText = this.settings.selectors.videoElementContainer + " { opacity: 0!important }";
        if (document.head) {
          document.head.appendChild(style);
        }
        return () => {
          if (style.isConnected) {
            document.head.removeChild(style);
          }
        };
      });
      this.sideEffects.add("wait for first video element", () => {
        const int = setInterval(() => {
          this.watchForVideoBeingAdded({ via: "first page load" });
        }, 100);
        return () => {
          clearInterval(int);
        };
      });
    }
    /**
     * @param {import("./util").VideoParams} params
     */
    addSmallDaxOverlay(params) {
      const containerElement = document.querySelector(this.settings.selectors.videoElementContainer);
      if (!containerElement || !(containerElement instanceof HTMLElement)) {
        console.error("no container element");
        return;
      }
      this.sideEffects.add("adding small dax \u{1F425} icon overlay", () => {
        const href = params.toPrivatePlayerUrl();
        const icon = new IconOverlay();
        icon.appendSmallVideoOverlay(containerElement, href, (href2) => {
          this.messages.openDuckPlayer(new OpenInDuckPlayerMsg({ href: href2 }));
        });
        return () => {
          icon.destroy();
        };
      });
    }
    /**
     * @param {{ignoreCache?: boolean, via?: string}} [opts]
     */
    watchForVideoBeingAdded(opts = {}) {
      const params = VideoParams.forWatchPage(this.environment.getPlayerPageHref());
      if (!params) {
        if (this.lastVideoId) {
          this.destroy();
          this.lastVideoId = null;
        }
        return;
      }
      const conditions = [
        // cache overridden
        opts.ignoreCache,
        // first visit
        !this.lastVideoId,
        // new video id
        this.lastVideoId && this.lastVideoId !== params.id
        // different
      ];
      if (conditions.some(Boolean)) {
        const videoElement = document.querySelector(this.settings.selectors.videoElement);
        const targetElement = document.querySelector(this.settings.selectors.videoElementContainer);
        if (!videoElement || !targetElement) {
          return null;
        }
        const userValues = this.userValues;
        this.lastVideoId = params.id;
        this.destroy();
        if ("enabled" in userValues.privatePlayerMode) {
          return this.addSmallDaxOverlay(params);
        }
        if ("alwaysAsk" in userValues.privatePlayerMode) {
          if (this.environment.hasOneTimeOverride()) return;
          if (this.ui.allowFirstVideo === true && !this.didAllowFirstVideo) {
            this.didAllowFirstVideo = true;
            return console.count("Allowing the first video");
          }
          if (this.userValues.overlayInteracted) {
            return this.addSmallDaxOverlay(params);
          }
          this.stopVideoFromPlaying();
          if (this.environment.layout === "mobile") {
            if (this.shouldShowDrawerVariant()) {
              const drawerTargetElement = document.querySelector(
                /** @type {string} */
                this.settings.selectors.drawerContainer
              );
              if (drawerTargetElement) {
                return this.appendMobileDrawer(targetElement, drawerTargetElement, params);
              }
            }
            return this.appendMobileOverlay(targetElement, params);
          }
          return this.appendDesktopOverlay(targetElement, params);
        }
      }
    }
    shouldShowDrawerVariant() {
      return this.settings.videoDrawer?.state === "enabled" && this.settings.selectors.drawerContainer;
    }
    bufferingFeedbackEnabled() {
      return this.settings.bufferingFeedback?.state === "enabled";
    }
    fullscreenGuardEnabled() {
      return this.settings.fullscreenGuard?.state === "enabled";
    }
    /**
     * @param {Element} targetElement
     * @param {import("./util").VideoParams} params
     */
    appendMobileOverlay(targetElement, params) {
      this.messages.sendPixel(new Pixel({ name: "overlay" }));
      this.appendedMobileVariant = "classic";
      this.sideEffects.add(`appending ${DDGVideoOverlayMobile.CUSTOM_TAG_NAME} to the page`, () => {
        const elem = (
          /** @type {DDGVideoOverlayMobile} */
          document.createElement(DDGVideoOverlayMobile.CUSTOM_TAG_NAME)
        );
        elem.testMode = this.environment.isTestMode();
        elem.text = mobileStrings(this.environment.strings("overlays.json"));
        elem.addEventListener(DDGVideoOverlayMobile.OPEN_INFO, () => this.messages.openInfo());
        elem.addEventListener(DDGVideoOverlayMobile.OPT_OUT, (e) => {
          return this.mobileOptOut(e.detail.remember).catch(console.error);
        });
        elem.addEventListener(DDGVideoOverlayMobile.OPT_IN, (e) => {
          return this.mobileOptIn(e.detail.remember, params).catch(console.error);
        });
        targetElement.appendChild(elem);
        return () => {
          document.querySelector(DDGVideoOverlayMobile.CUSTOM_TAG_NAME)?.remove();
        };
      });
      this.keepOverlayOutOfFullscreen();
    }
    /**
     * @param {Element} targetElement
     * @param {Element} drawerTargetElement
     * @param {import("./util").VideoParams} params
     */
    appendMobileDrawer(targetElement, drawerTargetElement, params) {
      this.messages.sendPixel(new Pixel({ name: "overlay" }));
      this.appendedMobileVariant = "drawer";
      this.sideEffects.add(
        `appending ${DDGVideoDrawerMobile.CUSTOM_TAG_NAME} and ${DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME} to the page`,
        () => {
          const thumbnailOverlay = (
            /** @type {DDGVideoThumbnailOverlay} */
            document.createElement(DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME)
          );
          thumbnailOverlay.testMode = this.environment.isTestMode();
          targetElement.appendChild(thumbnailOverlay);
          const drawer = (
            /** @type {DDGVideoDrawerMobile} */
            document.createElement(DDGVideoDrawerMobile.CUSTOM_TAG_NAME)
          );
          drawer.testMode = this.environment.isTestMode();
          drawer.text = mobileStrings(this.environment.strings("overlays.json"));
          drawer.addEventListener(DDGVideoDrawerMobile.OPEN_INFO, () => this.messages.openInfo());
          drawer.addEventListener(DDGVideoDrawerMobile.OPT_OUT, (e) => {
            return this.mobileOptOut(e.detail.remember).catch(console.error);
          });
          drawer.addEventListener(DDGVideoDrawerMobile.DISMISS, () => {
            return this.dismissOverlay();
          });
          drawer.addEventListener(DDGVideoDrawerMobile.THUMBNAIL_CLICK, () => {
            return this.dismissOverlay();
          });
          drawer.addEventListener(DDGVideoDrawerMobile.OPT_IN, (e) => {
            return this.mobileOptIn(e.detail.remember, params).catch(console.error);
          });
          drawerTargetElement.appendChild(drawer);
          if (thumbnailOverlay.container) {
            this.appendThumbnail(thumbnailOverlay.container);
          }
          return () => {
            document.querySelector(DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME)?.remove();
            drawer?.onAnimationEnd(() => {
              document.querySelector(DDGVideoDrawerMobile.CUSTOM_TAG_NAME)?.remove();
            });
          };
        }
      );
      this.keepOverlayOutOfFullscreen();
    }
    /**
     * @param {Element} targetElement
     * @param {import("./util").VideoParams} params
     */
    appendDesktopOverlay(targetElement, params) {
      this.messages.sendPixel(new Pixel({ name: "overlay" }));
      this.sideEffects.add(`appending ${DDGVideoOverlay.CUSTOM_TAG_NAME} to the page`, () => {
        const elem = new DDGVideoOverlay({
          environment: this.environment,
          params,
          ui: this.ui,
          manager: this
        });
        targetElement.appendChild(elem);
        return () => {
          document.querySelector(DDGVideoOverlay.CUSTOM_TAG_NAME)?.remove();
        };
      });
    }
    /**
     * A scroll gesture can fullscreen YouTube's player container. Our overlays sit inside
     * `#movie_player` and stretch to the screen, but `#player-control-container` is outside
     * that stacking context and hit-tests above them, so every tap lands on YouTube with no
     * chrome left to escape to. Call this after appending, so the first check sees the overlay.
     */
    keepOverlayOutOfFullscreen() {
      if (!this.fullscreenGuardEnabled()) return;
      if (this.environment.platform.name !== "android") return;
      this.sideEffects.add("leaving fullscreen while an overlay is showing", () => {
        const onChange = () => {
          if (!document.fullscreenElement) return;
          if (!document.querySelector(OVERLAY_SELECTOR)) return;
          Promise.resolve(document.exitFullscreen?.()).catch(() => {
          });
        };
        document.addEventListener("fullscreenchange", onChange);
        onChange();
        return () => document.removeEventListener("fullscreenchange", onChange);
      });
    }
    /**
     * Just brute-force calling video.pause() for as long as the user is seeing the overlay.
     */
    stopVideoFromPlaying() {
      this.sideEffects.add(`pausing the <video> element with selector '${this.settings.selectors.videoElement}'`, () => {
        const int = setInterval(() => {
          const video = (
            /** @type {HTMLVideoElement} */
            document.querySelector(this.settings.selectors.videoElement)
          );
          if (video?.isConnected) {
            video.pause();
          }
        }, 10);
        return () => {
          clearInterval(int);
          const video = (
            /** @type {HTMLVideoElement} */
            document.querySelector(this.settings.selectors.videoElement)
          );
          if (video?.isConnected) {
            void video.play();
          }
        };
      });
    }
    /**
     * @param {HTMLElement} overlayElement
     */
    appendThumbnail(overlayElement) {
      const params = VideoParams.forWatchPage(this.environment.getPlayerPageHref());
      if (!params) return;
      const imageUrl = this.environment.getLargeThumbnailSrc(params.id);
      appendImageAsBackground(overlayElement, ".ddg-vpo-bg", imageUrl);
    }
    /**
     * If the checkbox was checked, this action means that we want to 'always'
     * use the private player
     *
     * But, if the checkbox was not checked, then we want to keep the state
     * as 'alwaysAsk'
     *
     * @param {boolean} remember
     * @param {VideoParams} params
     */
    userOptIn(remember, params) {
      let privatePlayerMode = { alwaysAsk: {} };
      if (remember) {
        this.messages.sendPixel(new Pixel({ name: "play.use", remember: "1" }));
        privatePlayerMode = { enabled: {} };
      } else {
        this.messages.sendPixel(new Pixel({ name: "play.use", remember: "0" }));
      }
      const outgoing = {
        overlayInteracted: false,
        privatePlayerMode
      };
      this.messages.setUserValues(outgoing).then(() => {
        if (this.environment.opensVideoOverlayLinksViaMessage) {
          return this.messages.openDuckPlayer(new OpenInDuckPlayerMsg({ href: params.toPrivatePlayerUrl() }));
        }
        return this.environment.setHref(params.toPrivatePlayerUrl());
      }).catch((e) => console.error("error setting user choice", e));
    }
    /**
     * @param {boolean} remember
     * @param {import("./util").VideoParams} params
     */
    userOptOut(remember, params) {
      if (remember) {
        this.messages.sendPixel(new Pixel({ name: "play.do_not_use", remember: "1" }));
        const privatePlayerMode = { alwaysAsk: {} };
        this.messages.setUserValues({
          privatePlayerMode,
          overlayInteracted: true
        }).then((values) => {
          this.userValues = values;
        }).then(() => this.watchForVideoBeingAdded({ ignoreCache: true, via: "userOptOut" })).catch((e) => console.error("could not set userChoice for opt-out", e));
      } else {
        this.messages.sendPixel(new Pixel({ name: "play.do_not_use", remember: "0" }));
        this.destroy();
        this.addSmallDaxOverlay(params);
      }
    }
    /**
     * @param {boolean} remember
     * @param {import("./util").VideoParams} params
     */
    async mobileOptIn(remember, params) {
      const pixel = remember ? new Pixel({ name: "play.use", remember: "1" }) : new Pixel({ name: "play.use", remember: "0" });
      this.messages.sendPixel(pixel);
      const outgoing = {
        overlayInteracted: false,
        privatePlayerMode: remember ? { enabled: {} } : { alwaysAsk: {} }
      };
      const result = await this.messages.setUserValues(outgoing);
      if (this.environment.debug) {
        console.log("did receive new values", result);
      }
      return this.messages.openDuckPlayer(new OpenInDuckPlayerMsg({ href: params.toPrivatePlayerUrl() }));
    }
    /**
     * @param {boolean} remember
     */
    async mobileOptOut(remember) {
      const pixel = remember ? new Pixel({ name: "play.do_not_use", remember: "1" }) : new Pixel({ name: "play.do_not_use", remember: "0" });
      this.messages.sendPixel(pixel);
      if (!remember) {
        this.destroy();
        this.showBufferingFeedbackUntilFirstFrame();
        return;
      }
      const next = {
        privatePlayerMode: { disabled: {} },
        overlayInteracted: false
      };
      if (this.environment.debug) {
        console.log("sending user values:", next);
      }
      const updatedValues = await this.messages.setUserValues(next);
      this.userValues = updatedValues;
      if (this.environment.debug) {
        console.log("user values response:", updatedValues);
      }
      this.destroy();
    }
    /**
     * After opt-out the <video> can take many seconds to present its first frame, and
     * YouTube paints nothing over the black player while it waits. Cover the player with
     * the video's poster and a YouTube-style spinner until the first frame lands.
     */
    showBufferingFeedbackUntilFirstFrame() {
      if (!this.bufferingFeedbackEnabled()) return;
      if (this.appendedMobileVariant === "drawer") return;
      const video = (
        /** @type {HTMLVideoElement | null} */
        document.querySelector(this.settings.selectors.videoElement)
      );
      const container = document.querySelector(this.settings.selectors.videoElementContainer);
      if (!video?.isConnected || !container) return;
      if (document.querySelector(DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME)) return;
      const { spinnerDelayMs, spinnerTimeoutMs } = this.settings.bufferingFeedback ?? {};
      this.sideEffects.add("holding poster + spinner until first video frame", () => {
        const overlay = (
          /** @type {DDGVideoThumbnailOverlay} */
          document.createElement(DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME)
        );
        overlay.testMode = this.environment.isTestMode();
        container.appendChild(overlay);
        overlay.setPosterCandidates(this.buildPosterCandidates(video));
        overlay.showLoadingState();
        const hold = holdUntilFirstFrame({
          container,
          video,
          overlay,
          timings: { spinnerDelayMs, spinnerTimeoutMs },
          onReport: (reason, elapsedMs, timedOut) => {
            this.messages.sendPixel(new Pixel({ name: "buffering.hold_removed", reason, elapsedMs, timedOut }));
          }
        });
        return () => hold.stop("torn_down");
      });
      this.keepOverlayOutOfFullscreen();
    }
    /**
     * Poster candidates for the buffering hold, cheapest source first.
     * @param {HTMLVideoElement} video
     * @returns {import('./poster.js').PosterCandidate[]}
     */
    buildPosterCandidates(video) {
      const candidates = [];
      if (video?.poster) candidates.push({ url: video.poster, source: "page" });
      const cued = document.querySelector(".ytp-cued-thumbnail-overlay-image, .ytp-cued-thumbnail-overlay");
      if (cued) {
        const match = getComputedStyle(cued).backgroundImage.match(/url\(["']?(.*?)["']?\)/);
        if (match?.[1]) candidates.push({ url: match[1], source: "page" });
      }
      const params = VideoParams.forWatchPage(this.environment.getPlayerPageHref());
      if (params) {
        candidates.push({ url: this.environment.getLargeThumbnailSrc(params.id), source: "ytimg" });
        candidates.push({ url: new URL(`/vi/${params.id}/hqdefault.jpg`, "https://i.ytimg.com").href, source: "ytimg" });
      }
      return candidates;
    }
    dismissOverlay() {
      const pixel = new Pixel({ name: "play.do_not_use.dismiss" });
      this.messages.sendPixel(pixel);
      return this.destroy();
    }
    /**
     * Remove elements, event listeners etc
     */
    destroy() {
      this.sideEffects.destroy();
    }
  };

  // src/features/duckplayer/components/index.js
  function registerCustomElements() {
    if (!customElementsGet(DDGVideoOverlay.CUSTOM_TAG_NAME)) {
      customElementsDefine(DDGVideoOverlay.CUSTOM_TAG_NAME, DDGVideoOverlay);
    }
    if (!customElementsGet(DDGVideoOverlayMobile.CUSTOM_TAG_NAME)) {
      customElementsDefine(DDGVideoOverlayMobile.CUSTOM_TAG_NAME, DDGVideoOverlayMobile);
    }
    if (!customElementsGet(DDGVideoDrawerMobile.CUSTOM_TAG_NAME)) {
      customElementsDefine(DDGVideoDrawerMobile.CUSTOM_TAG_NAME, DDGVideoDrawerMobile);
    }
    if (!customElementsGet(DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME)) {
      customElementsDefine(DDGVideoThumbnailOverlay.CUSTOM_TAG_NAME, DDGVideoThumbnailOverlay);
    }
  }

  // src/features/duckplayer/overlays.js
  async function initOverlays(settings, environment, messages) {
    const domState = new DomState();
    let initialSetup;
    try {
      initialSetup = await messages.initialSetup();
    } catch (e) {
      console.warn(e);
      return;
    }
    if (!initialSetup) {
      console.warn("cannot continue without user settings");
      return;
    }
    let { userValues, ui } = initialSetup;
    let thumbnails = thumbnailsFeatureFromOptions({ userValues, settings, messages, environment, ui });
    let videoOverlays = videoOverlaysFeatureFromSettings({ userValues, settings, messages, environment, ui });
    if (thumbnails || videoOverlays) {
      if (videoOverlays) {
        registerCustomElements();
        videoOverlays?.init("page-load");
      }
      domState.onLoaded(() => {
        thumbnails?.init();
        if (videoOverlays) {
          let prev = globalThis.location.href;
          setInterval(() => {
            if (globalThis.location.href !== prev) {
              videoOverlays?.init("href-changed");
            }
            prev = globalThis.location.href;
          }, 500);
        }
      });
    }
    function update() {
      thumbnails?.destroy();
      videoOverlays?.destroy();
      thumbnails = thumbnailsFeatureFromOptions({ userValues, settings, messages, environment, ui });
      thumbnails?.init();
      videoOverlays = videoOverlaysFeatureFromSettings({ userValues, settings, messages, environment, ui });
      videoOverlays?.init("preferences-changed");
    }
    messages.onUserValuesChanged((_userValues) => {
      userValues = _userValues;
      update();
    });
    messages.onUIValuesChanged((_ui) => {
      ui = _ui;
      update();
    });
  }
  function thumbnailsFeatureFromOptions(options) {
    return thumbnailOverlays(options) || clickInterceptions(options);
  }
  function thumbnailOverlays({ userValues, settings, messages, environment, ui }) {
    if (settings.thumbnailOverlays.state !== "enabled") return null;
    const conditions = [
      // must be in 'always ask' mode
      "alwaysAsk" in userValues.privatePlayerMode,
      // must not be set to play in DuckPlayer
      ui?.playInDuckPlayer !== true,
      // must be a desktop layout
      environment.layout === "desktop"
    ];
    if (!conditions.every(Boolean)) return null;
    return new Thumbnails({
      environment,
      settings,
      messages
    });
  }
  function clickInterceptions({ userValues, settings, messages, environment, ui }) {
    if (settings.clickInterception.state !== "enabled") return null;
    const conditions = [
      // either enabled via prefs
      "enabled" in userValues.privatePlayerMode,
      // or has a one-time override
      ui?.playInDuckPlayer === true
    ];
    if (!conditions.some(Boolean)) return null;
    return new ClickInterception({
      environment,
      settings,
      messages
    });
  }
  function videoOverlaysFeatureFromSettings({ userValues, settings, messages, environment, ui }) {
    if (settings.videoOverlays.state !== "enabled") return void 0;
    return new VideoOverlay({ userValues, settings, environment, messages, ui });
  }

  // src/features/duck-player.js
  var DuckPlayerFeature = class extends ContentFeature {
    init(args) {
      if (isBeingFramed()) return;
      const overlaySettings = this.getFeatureSetting("overlays");
      const overlaysEnabled = overlaySettings?.youtube?.state === "enabled";
      const serpProxyEnabled = overlaySettings?.serpProxy?.state === "enabled";
      if (!overlaysEnabled && !serpProxyEnabled) {
        return;
      }
      if (!this.messaging) {
        throw new Error("cannot operate duck player without a messaging backend");
      }
      const locale = args?.locale || args?.language || "en";
      const env = new Environment({
        debug: this.isDebug,
        injectName: "android",
        platform: this.platform,
        locale
      });
      const comms = new DuckPlayerOverlayMessages(this.messaging, env);
      if (overlaysEnabled) {
        void initOverlays(overlaySettings.youtube, env, comms);
      } else if (serpProxyEnabled) {
        comms.serpProxy();
      }
    }
  };

  // src/features/message-bridge.js
  var MessageBridge = class extends ContentFeature {
    constructor() {
      super(...arguments);
      /** @type {Captured} */
      __publicField(this, "captured", { dispatchEvent, addEventListener, CustomEvent: CustomEvent2 });
      /**
       * A mapping of feature names to instances of `Messaging`.
       * This allows the bridge to handle more than 1 feature at a time.
       * @type {Map<string, Messaging>}
       */
      __publicField(this, "proxies", new Map2());
      /**
       * If any subscriptions are created, we store the cleanup functions
       * for later use.
       * @type {Map<string, () => void>}
       */
      __publicField(this, "subscriptions", new Map2());
      /**
       * This side of the bridge can only be instantiated once,
       * so we use this flag to ensure we can handle multiple invocations
       */
      __publicField(this, "installed", false);
    }
    init(args) {
      if (isBeingFramed() || !isSecureContext) return;
      if (!args.messageSecret) return;
      const { captured: captured2 } = this;
      function appendToken(eventName) {
        return `${eventName}-${args.messageSecret}`;
      }
      const reply = (incoming) => {
        if (!args.messageSecret) return this.log.info("ignoring because args.messageSecret was absent");
        const eventName = appendToken(incoming.name + "-" + incoming.id);
        const event = new captured2.CustomEvent(eventName, { detail: incoming });
        captured2.dispatchEvent(event);
      };
      const accept = (ClassType, callback) => {
        captured2.addEventListener(appendToken(ClassType.NAME), (e) => {
          this.log.info(`${ClassType.NAME}`, JSON.stringify(e.detail));
          const instance = ClassType.create(e.detail);
          if (instance) {
            callback(instance);
          } else {
            this.log.info("Failed to create an instance");
          }
        });
      };
      this.log.info(`bridge is installing...`);
      accept(InstallProxy, (install) => {
        this.installProxyFor(install, args.messagingConfig, reply);
      });
      accept(ProxyNotification, (notification) => this.proxyNotification(notification));
      accept(ProxyRequest, (request) => this.proxyRequest(request, reply));
      accept(SubscriptionRequest, (subscription) => this.proxySubscription(subscription, reply));
      accept(SubscriptionUnsubscribe, (unsubscribe) => this.removeSubscription(unsubscribe.id));
    }
    /**
     * Installing a feature proxy is the act of creating a fresh instance of 'Messaging', but
     * using the same underlying transport
     *
     * @param {InstallProxy} install
     * @param {import('@duckduckgo/messaging').MessagingConfig} config
     * @param {(payload: {name: string; id: string} & Record<string, any>) => void} reply
     */
    installProxyFor(install, config, reply) {
      const { id, featureName } = install;
      if (this.proxies.has(featureName)) return this.log.info("ignoring `installProxyFor` because it exists", featureName);
      const allowed = this.getFeatureSettingEnabled(featureName);
      if (!allowed) {
        return this.log.info("not installing proxy, because", featureName, "was not enabled");
      }
      const ctx = { ...this.messaging.messagingContext, featureName };
      const messaging = new Messaging(ctx, config);
      this.proxies.set(featureName, messaging);
      this.log.info("did install proxy for ", featureName);
      reply(new DidInstall({ id }));
    }
    /**
     * @param {ProxyRequest} request
     * @param {(payload: {name: string; id: string} & Record<string, any>) => void} reply
     */
    async proxyRequest(request, reply) {
      const { id, featureName, method, params } = request;
      const proxy = this.proxies.get(featureName);
      if (!proxy) return this.log.info("proxy was not installed for ", featureName);
      this.log.info("will proxy", request);
      try {
        const result = await proxy.request(method, params);
        const responseEvent = new ProxyResponse({
          method,
          featureName,
          result,
          id
        });
        reply(responseEvent);
      } catch (e) {
        const errorResponseEvent = new ProxyResponse({
          method,
          featureName,
          error: { message: e.message },
          id
        });
        reply(errorResponseEvent);
      }
    }
    /**
     * @param {SubscriptionRequest} subscription
     * @param {(payload: {name: string; id: string} & Record<string, any>) => void} reply
     */
    proxySubscription(subscription, reply) {
      const { id, featureName, subscriptionName } = subscription;
      const proxy = this.proxies.get(subscription.featureName);
      if (!proxy) return this.log.info("proxy was not installed for", featureName);
      this.log.info("will setup subscription", subscription);
      const prev = this.subscriptions.get(id);
      if (prev) {
        this.removeSubscription(id);
      }
      const unsubscribe = proxy.subscribe(subscriptionName, (data) => {
        const responseEvent = new SubscriptionResponse({
          subscriptionName,
          featureName,
          params: data,
          id
        });
        reply(responseEvent);
      });
      this.subscriptions.set(id, unsubscribe);
    }
    /**
     * @param {string} id
     */
    removeSubscription(id) {
      const unsubscribe = this.subscriptions.get(id);
      this.log.info(`will remove subscription`, id);
      unsubscribe?.();
      this.subscriptions.delete(id);
    }
    /**
     * @param {ProxyNotification} notification
     */
    proxyNotification(notification) {
      const proxy = this.proxies.get(notification.featureName);
      if (!proxy) return this.log.info("proxy was not installed for", notification.featureName);
      this.log.info("will proxy notification", notification);
      proxy.notify(notification.method, notification.params);
    }
    load(_args2) {
    }
  };
  var message_bridge_default = MessageBridge;

  // src/features/favicon.js
  function getFaviconList() {
    const selectors = [
      "link[href][rel='favicon']",
      // `rel*='icon'` also matches Safari's `rel="mask-icon"` (safari-pinned-tab.svg) — a monochrome
      // tint mask, not a real favicon, that renders as a solid black square. Exclude it via `:not`.
      // Non-mask icons, including SVG favicons, are still matched.
      "link[href][rel*='icon']:not([rel~='mask-icon' i])",
      "link[href][rel='apple-touch-icon']",
      "link[href][rel='apple-touch-icon-precomposed']"
    ];
    const elements = document.head.querySelectorAll(selectors.join(","));
    return Array.from(elements).filter((el) => el instanceof HTMLLinkElement).map((link) => {
      const href = link.href || "";
      const rel = link.getAttribute("rel") || "";
      const type = link.type || "";
      return { href, rel, type };
    });
  }

  // src/features/page-context.js
  var MSG_PAGE_CONTEXT_RESPONSE = "collectionResult";
  var MAX_JSON_LD_DEPTH = 32;
  function checkNodeIsVisible(node) {
    try {
      const style = window.getComputedStyle(node);
      if (style.display === "none" || style.visibility === "hidden" || parseFloat(style.opacity) === 0) {
        return false;
      }
      return true;
    } catch (e) {
      return false;
    }
  }
  function collapseWhitespace(str) {
    return typeof str === "string" ? str.replace(/\s+/g, " ") : "";
  }
  function isHtmlElement(node) {
    return node.nodeType === Node.ELEMENT_NODE;
  }
  function getSameOriginIframeDocument(iframe) {
    const src = iframe.src;
    if (iframe.hasAttribute("sandbox") && !iframe.sandbox.contains("allow-scripts")) {
      return null;
    }
    if (src && src !== "about:blank" && src !== "") {
      try {
        const iframeUrl = new URL(src, window.location.href);
        if (iframeUrl.origin !== window.location.origin) {
          return null;
        }
      } catch (e) {
        return null;
      }
    }
    try {
      const doc = iframe.contentDocument;
      if (doc && doc.documentElement) {
        return doc;
      }
    } catch (e) {
      return null;
    }
    return null;
  }
  function domToMarkdownChildren(childNodes, settings, depth = 0) {
    if (depth > settings.maxDepth) {
      return "";
    }
    let children = "";
    for (const childNode of childNodes) {
      const childContent = domToMarkdown(childNode, settings, depth + 1);
      children += childContent;
      if (children.length > settings.maxLength) {
        children = children.substring(0, settings.maxLength) + "...";
        break;
      }
    }
    return children;
  }
  function domToMarkdown(node, settings, depth = 0) {
    if (depth > settings.maxDepth) {
      return "";
    }
    if (node.nodeType === Node.TEXT_NODE) {
      return collapseWhitespace(node.textContent);
    }
    if (!isHtmlElement(node)) {
      return "";
    }
    if (!checkNodeIsVisible(node) || settings.excludeSelectors && node.matches(settings.excludeSelectors)) {
      return "";
    }
    const tag = node.tagName.toLowerCase();
    let children = domToMarkdownChildren(node.childNodes, settings, depth + 1);
    if (node.shadowRoot) {
      children += domToMarkdownChildren(node.shadowRoot.childNodes, settings, depth + 1);
    }
    switch (tag) {
      case "strong":
      case "b":
        return `**${children}**`;
      case "em":
      case "i":
        return `*${children}*`;
      case "h1":
        return `
# ${children}
`;
      case "h2":
        return `
## ${children}
`;
      case "h3":
        return `
### ${children}
`;
      case "p":
        return `${children}
`;
      case "br":
        return `
`;
      case "img":
        return `
![${getAttributeOrBlank(node, "alt")}](${getAttributeOrBlank(node, "src")})
`;
      case "ul":
      case "ol":
        return `
${children}
`;
      case "li":
        return `
- ${collapseAndTrim(children)}
`;
      case "a":
        return getLinkText(node, children, settings);
      case "iframe": {
        if (!settings.includeIframes) {
          return children;
        }
        const iframeDoc = getSameOriginIframeDocument(
          /** @type {HTMLIFrameElement} */
          node
        );
        if (iframeDoc && iframeDoc.body) {
          const iframeContent = domToMarkdown(iframeDoc.body, settings, depth + 1);
          return iframeContent ? `

--- Iframe Content ---
${iframeContent}
--- End Iframe ---

` : children;
        }
        return children;
      }
      default:
        return children;
    }
  }
  function getAttributeOrBlank(node, attr) {
    const attrValue = node.getAttribute(attr) ?? "";
    return attrValue.trim();
  }
  function collapseAndTrim(str) {
    return collapseWhitespace(str).trim();
  }
  function getLinkText(node, children, settings) {
    const href = node.getAttribute("href");
    const trimmedContent = collapseAndTrim(children);
    if (settings.trimBlankLinks && trimmedContent.length === 0) {
      return "";
    }
    return href && !settings.stripLinkUrls ? `[${trimmedContent}](${href})` : collapseWhitespace(children);
  }
  function isRendered(el) {
    const hasBox = typeof el.checkVisibility === "function" ? el.checkVisibility() : el.getClientRects().length > 0;
    if (hasBox) {
      return true;
    }
    const parent = el.parentElement;
    return parent !== null && window.getComputedStyle(el).display === "contents" && isRendered(parent);
  }
  function isExtractable(el, excludeSelectors) {
    let node = el;
    while (node) {
      if (!checkNodeIsVisible(node) || excludeSelectors && node.matches(excludeSelectors)) {
        return false;
      }
      node = node === document.body ? null : node.parentElement;
    }
    return true;
  }
  function selectLargestVisibleRoot(candidates, { bodyTextLength, minCoverage, maxCandidates, isEligible, textLength = (el) => el instanceof HTMLElement ? el.innerText.length : 0 }) {
    let best = null;
    let bestLength = 0;
    let examined = 0;
    for (let i = 0; i < candidates.length && examined < maxCandidates; i++) {
      const el = candidates[i];
      if (!el || best?.contains(el)) {
        continue;
      }
      examined++;
      if (!isEligible(el)) {
        continue;
      }
      const length = textLength(el);
      if (length > bestLength) {
        best = el;
        bestLength = length;
      }
    }
    if (!best || bestLength < bodyTextLength * minCoverage) {
      return null;
    }
    return best;
  }
  function extractPageTypeSignals(document2, { maxTypes = 10, maxBlockLength = 1e5 } = {}) {
    return {
      jsonLdType: extractJsonLdTypes(document2, maxTypes, maxBlockLength),
      ogType: extractOgType(document2),
      lang: extractLang(document2)
    };
  }
  function extractJsonLdTypes(document2, maxTypes, maxBlockLength) {
    const types = new Set2();
    const recordType = (value) => {
      if (types.size >= maxTypes) return;
      if (typeof value !== "string") return;
      const type = value.trim();
      if (type) types.add(type);
    };
    const blocks = document2.querySelectorAll('script[type="application/ld+json" i]');
    for (const block of blocks) {
      if (types.size >= maxTypes) break;
      const text2 = block.textContent || "";
      if (!text2 || text2.length > maxBlockLength) continue;
      let data;
      try {
        data = JSONparse(text2);
      } catch (e) {
        continue;
      }
      collectJsonLdTypes(data, recordType);
    }
    return Array.from(types);
  }
  function collectJsonLdTypes(node, recordType, depth = 0) {
    if (depth > MAX_JSON_LD_DEPTH) return;
    if (Array.isArray(node)) {
      for (const item of node) collectJsonLdTypes(item, recordType, depth + 1);
      return;
    }
    if (!node || typeof node !== "object") return;
    const obj = (
      /** @type {Record<string, unknown>} */
      node
    );
    if (hasOwnProperty.call(obj, "@type")) {
      const type = obj["@type"];
      if (Array.isArray(type)) {
        for (const value of type) recordType(value);
      } else if (type != null) {
        recordType(type);
      }
    }
    if (hasOwnProperty.call(obj, "@graph")) {
      collectJsonLdTypes(obj["@graph"], recordType, depth + 1);
    }
  }
  function extractOgType(document2) {
    const meta = document2.querySelector('meta[property="og:type"]');
    const content = meta?.getAttribute("content");
    const trimmed = typeof content === "string" ? content.trim() : "";
    return trimmed || null;
  }
  function extractLang(document2) {
    return (document2.documentElement?.getAttribute("lang") || "").trim();
  }
  var _cachedContent, _cachedTimestamp, _delayedRecheckTimer, _activeCapture;
  var PageContext = class extends ContentFeature {
    constructor() {
      super(...arguments);
      /** @type {any} */
      __privateAdd(this, _cachedContent);
      __privateAdd(this, _cachedTimestamp, 0);
      /** @type {MutationObserver | null} */
      __publicField(this, "mutationObserver", null);
      __publicField(this, "lastSentContent", null);
      /** @type {ReturnType<typeof setTimeout> | null} */
      __privateAdd(this, _delayedRecheckTimer, null);
      __publicField(this, "recheckCount", 0);
      __publicField(this, "recheckLimit", 0);
      /** @type {boolean} */
      __privateAdd(this, _activeCapture, true);
    }
    get shouldListenForUrlChanges() {
      return __privateGet(this, _activeCapture) && this.getFeatureSettingEnabled("subscribeToUrlChange", "enabled");
    }
    get shouldActivate() {
      if (isBeingFramed() || isDuckAi()) {
        return false;
      }
      const tabUrl = getTabUrl();
      if (tabUrl?.protocol === "duck:") {
        return false;
      }
      return true;
    }
    init() {
      this.recheckLimit = this.getFeatureSetting("recheckLimit") || 5;
      if (!this.shouldActivate) {
        return;
      }
      __privateSet(this, _activeCapture, !this.getFeatureSettingEnabled("activeCaptureOnFirstMessage", "disabled"));
      this.setupListeners();
    }
    resetRecheckCount() {
      this.recheckCount = 0;
    }
    /**
     * Sets up all listeners. When activeCaptureOnFirstMessage is enabled,
     * active capture listeners are deferred until the first collect message.
     */
    setupListeners() {
      if (this.getFeatureSettingEnabled("subscribeToCollect", "enabled")) {
        this.messaging.subscribe("collect", () => {
          this.invalidateCache();
          this.handleContentCollectionRequest();
          if (!__privateGet(this, _activeCapture)) {
            __privateSet(this, _activeCapture, true);
            this.log.info("First native message received, activating capture");
            this.setupActiveCaptureListeners();
          }
        });
      }
      if (__privateGet(this, _activeCapture)) {
        this.setupActiveCaptureListeners();
      } else {
        this.log.info("Active capture gated behind first native message");
      }
    }
    /**
     * Sets up listeners that actively capture page content.
     * These are the listeners that can be gated behind the first native message.
     */
    setupActiveCaptureListeners() {
      this.log.info("Setting up active capture listeners");
      this.observeContentChanges();
      if (this.getFeatureSettingEnabled("subscribeToLoad", "enabled")) {
        window.addEventListener("load", () => {
          this.handleContentCollectionRequest();
        });
      }
      if (this.getFeatureSettingEnabled("subscribeToHashChange", "enabled")) {
        window.addEventListener("hashchange", () => {
          this.handleContentCollectionRequest();
        });
      }
      if (this.getFeatureSettingEnabled("subscribeToPageShow", "enabled")) {
        window.addEventListener("pageshow", () => {
          this.handleContentCollectionRequest();
        });
      }
      if (this.getFeatureSettingEnabled("subscribeToVisibilityChange", "enabled")) {
        window.addEventListener("visibilitychange", () => {
          if (document.visibilityState === "hidden") {
            return;
          }
          this.handleContentCollectionRequest();
        });
      }
      if (this.getFeatureSettingEnabled("collectOnInit", "enabled")) {
        if (document.body) {
          this.setup();
        } else {
          window.addEventListener(
            "DOMContentLoaded",
            () => {
              this.setup();
            },
            { once: true }
          );
        }
      }
    }
    /**
     * @param {NavigationType} _navigationType
     */
    urlChanged(_navigationType) {
      if (!this.shouldListenForUrlChanges || !this.shouldActivate) {
        return;
      }
      this.handleContentCollectionRequest();
    }
    setup() {
      this.handleContentCollectionRequest();
      this.startObserving();
    }
    get cachedContent() {
      if (!__privateGet(this, _cachedContent) || this.isCacheExpired()) {
        if (__privateGet(this, _cachedContent)) {
          this.invalidateCache();
        }
        return void 0;
      }
      return __privateGet(this, _cachedContent);
    }
    invalidateCache() {
      this.log.info("Invalidating cache");
      __privateSet(this, _cachedContent, void 0);
      __privateSet(this, _cachedTimestamp, 0);
      this.stopObserving();
    }
    /**
     * Clear all pending timers
     */
    clearTimers() {
      if (__privateGet(this, _delayedRecheckTimer)) {
        clearTimeout(__privateGet(this, _delayedRecheckTimer));
        __privateSet(this, _delayedRecheckTimer, null);
      }
    }
    set cachedContent(content) {
      if (content === void 0) {
        this.invalidateCache();
        return;
      }
      __privateSet(
        this,
        _cachedContent,
        /** @type {any} */
        content
      );
      __privateSet(this, _cachedTimestamp, Date.now());
      this.startObserving();
    }
    isCacheExpired() {
      const cacheExpiration = this.getFeatureSetting("cacheExpiration") || 3e4;
      return Date.now() - __privateGet(this, _cachedTimestamp) > cacheExpiration;
    }
    observeContentChanges() {
      if (window.MutationObserver && this.getFeatureSettingEnabled("observeMutations", "enabled")) {
        this.mutationObserver = new MutationObserver((_mutations) => {
          this.log.info("MutationObserver", _mutations);
          this.cachedContent = void 0;
          this.scheduleDelayedRecheck();
        });
        this.startObserving();
      }
    }
    /**
     * Schedule a delayed recheck after navigation events
     */
    scheduleDelayedRecheck() {
      this.clearTimers();
      if (this.recheckLimit > 0 && this.recheckCount >= this.recheckLimit) {
        return;
      }
      const delayMs = this.getFeatureSetting("navigationRecheckDelayMs") || 1500;
      this.log.info("Scheduling delayed recheck", { delayMs });
      __privateSet(this, _delayedRecheckTimer, setTimeout(() => {
        this.log.info("Performing delayed recheck after navigation");
        this.recheckCount++;
        this.invalidateCache();
        this.handleContentCollectionRequest(false);
      }, delayMs));
    }
    startObserving() {
      this.log.info("Starting observing", this.mutationObserver, __privateGet(this, _cachedContent));
      if (this.mutationObserver && __privateGet(this, _cachedContent) && !this.isObserving && document.body) {
        this.isObserving = true;
        this.mutationObserver.observe(document.body, {
          childList: true,
          subtree: true,
          characterData: true
        });
      }
    }
    stopObserving() {
      if (this.mutationObserver) {
        this.mutationObserver.disconnect();
        this.isObserving = false;
      }
    }
    handleContentCollectionRequest(resetRecheckCount = true) {
      this.log.info("Handling content collection request");
      if (resetRecheckCount) {
        this.resetRecheckCount();
      }
      try {
        const content = this.collectPageContent();
        this.sendContentResponse(content);
      } catch (error) {
        this.sendErrorResponse(error);
      }
    }
    collectPageContent() {
      if (this.cachedContent) {
        this.log.info("Returning cached content", this.cachedContent);
        return this.cachedContent;
      }
      const mainContent = this.getMainContent();
      const truncated = mainContent.endsWith("...");
      const content = {
        favicon: getFaviconList(),
        title: this.getPageTitle(),
        content: mainContent,
        truncated,
        fullContentLength: this.fullContentLength,
        // Include full content length before truncation
        timestamp: Date.now(),
        url: window.location.href
      };
      if (this.getFeatureSettingEnabled("includeMetaDescription", "disabled")) {
        content.metaDescription = this.getMetaDescription();
      }
      if (this.getFeatureSettingEnabled("includeHeadings", "disabled")) {
        content.headings = this.getHeadings();
      }
      if (this.getFeatureSettingEnabled("includeLinks", "disabled")) {
        content.links = this.getLinks();
      }
      if (this.getFeatureSettingEnabled("includeImages", "disabled")) {
        content.images = this.getImages();
      }
      if (this.getFeatureSettingEnabled("includePageTypeSignals", "disabled")) {
        content.pageTypeSignals = this.getPageTypeSignals();
      }
      if (content.content.length > 0) {
        this.cachedContent = content;
      }
      return content;
    }
    getPageTitle() {
      const title = document.title || "";
      const maxTitleLength = this.getFeatureSetting("maxTitleLength") || 100;
      if (title.length > maxTitleLength) {
        return title.substring(0, maxTitleLength).trim() + "...";
      }
      return title;
    }
    getMetaDescription() {
      const metaDesc = document.querySelector('meta[name="description"]');
      return metaDesc ? metaDesc.getAttribute("content") || "" : "";
    }
    getMainContent() {
      const maxLength = this.getFeatureSetting("maxContentLength") || 9500;
      const upperLimit = this.getFeatureSetting("upperLimit") || 5e5;
      const maxDepth = this.getFeatureSetting("maxDepth") || 5e3;
      let excludeSelectors = this.getFeatureSetting("excludeSelectors") || [".ad", ".sidebar", ".footer", ".nav", ".header"];
      const excludedInertElements = this.getFeatureSetting("excludedInertElements") || [
        "img",
        // Note we're currently disabling images which we're handling in domToMarkdown (this can be per-site enabled in the config if needed).
        "script",
        "style",
        "link",
        "meta",
        "noscript",
        "svg",
        "canvas"
      ];
      excludeSelectors = excludeSelectors.concat(excludedInertElements);
      const excludeSelectorsString = excludeSelectors.join(",");
      let content = "";
      let contentRoot = this.findContentRoot(excludeSelectorsString) || document.body;
      const extractContent = (root) => {
        this.log.info("Getting content", root);
        const result = domToMarkdown(root, {
          maxLength: upperLimit,
          maxDepth,
          includeIframes: this.getFeatureSettingEnabled("includeIframes", "enabled"),
          excludeSelectors: excludeSelectorsString,
          trimBlankLinks: this.getFeatureSettingEnabled("trimBlankLinks", "enabled"),
          stripLinkUrls: this.getFeatureSettingEnabled("stripLinkUrls", "disabled")
        }).trim();
        this.log.info("Content markdown", result, root);
        return result;
      };
      if (contentRoot) {
        content += extractContent(contentRoot);
      }
      if (content.length === 0 && contentRoot !== document.body && this.getFeatureSettingEnabled("bodyFallback", "enabled")) {
        contentRoot = document.body;
        content += extractContent(contentRoot);
      }
      this.fullContentLength = content.length;
      if (content.length > maxLength) {
        this.log.info("Truncating content", {
          content,
          contentLength: content.length,
          maxLength
        });
        content = content.substring(0, maxLength) + "...";
      }
      return content;
    }
    /**
     * @param {string} excludeSelectors
     * @returns {Element | null}
     */
    findContentRoot(excludeSelectors) {
      const selector = this.getFeatureSetting("mainContentSelector") || "main, article, .content, .main, #content, #main";
      const candidates = document.querySelectorAll(selector);
      const first = candidates[0] ?? null;
      const minMainContentLength = this.getFeatureSetting("mainContentLength") || 100;
      if (!first || !this.getFeatureSettingEnabled("mainContentFallback", "enabled")) {
        return first && first.innerHTML.trim().length > minMainContentLength ? first : null;
      }
      const bodyTextLength = document.body?.innerText.length ?? 0;
      const firstLength = first instanceof HTMLElement ? first.innerText.length : 0;
      const firstIsUsable = isRendered(first) && firstLength > minMainContentLength;
      if (!firstIsUsable) {
        return selectLargestVisibleRoot(candidates, {
          bodyTextLength,
          minCoverage: this.getFeatureSetting("minRootCoverage") || 0.35,
          maxCandidates: this.getFeatureSetting("maxRootCandidates") || 100,
          isEligible: (el) => isExtractable(el, excludeSelectors)
        });
      }
      const minCoverage = this.getFeatureSetting("minMainContentCoverage") || 0.25;
      return firstLength < bodyTextLength * minCoverage ? null : first;
    }
    getHeadings() {
      const headings = [];
      const headingSelector = this.getFeatureSetting("headingSelector") || "h1, h2, h3, h4, h5, h6";
      const headingElements = document.querySelectorAll(headingSelector);
      headingElements.forEach((heading) => {
        const level = parseInt(heading.tagName.charAt(1));
        const text2 = heading.textContent?.trim();
        if (text2) {
          headings.push({ level, text: text2 });
        }
      });
      return headings;
    }
    getLinks() {
      const links = [];
      const linkSelector = this.getFeatureSetting("linkSelector") || "a[href]";
      const linkElements = document.querySelectorAll(linkSelector);
      linkElements.forEach((link) => {
        const text2 = link.textContent?.trim();
        const href = link.getAttribute("href");
        if (text2 && href && text2.length > 0) {
          links.push({ text: text2, href });
        }
      });
      return links;
    }
    getPageTypeSignals() {
      return extractPageTypeSignals(document, {
        maxTypes: this.getFeatureSetting("maxPageTypeSignals") || 10,
        maxBlockLength: this.getFeatureSetting("maxJsonLdBlockLength") || 1e5
      });
    }
    getImages() {
      const images = [];
      const imgSelector = this.getFeatureSetting("imgSelector") || "img";
      const imgElements = document.querySelectorAll(imgSelector);
      imgElements.forEach((img) => {
        const alt = img.getAttribute("alt") || "";
        const src = img.getAttribute("src") || "";
        if (src) {
          images.push({ alt, src });
        }
      });
      return images;
    }
    sendContentResponse(content) {
      if (this.lastSentContent && this.lastSentContent === content) {
        this.log.info("Content already sent");
        return;
      }
      this.lastSentContent = content;
      this.log.info("Sending content response", content);
      this.messaging.notify(MSG_PAGE_CONTEXT_RESPONSE, {
        // TODO: This is a hack to get the data to the browser. We should probably not be paying this cost.
        serializedPageData: JSON.stringify(content)
      });
    }
    sendErrorResponse(error) {
      this.log.error("Error sending content response", error);
      this.messaging.notify(MSG_PAGE_CONTEXT_RESPONSE, {
        success: false,
        error: error.message || "Unknown error occurred",
        timestamp: Date.now()
      });
    }
  };
  _cachedContent = new WeakMap();
  _cachedTimestamp = new WeakMap();
  _delayedRecheckTimer = new WeakMap();
  _activeCapture = new WeakMap();

  // src/features/browser-ui-lock.js
  var BrowserUiLock = class extends ContentFeature {
    constructor() {
      super(...arguments);
      /** @type {boolean | null} Null ensures the first evaluation always sends a notification */
      __publicField(this, "_currentLockState", null);
      /** @type {MutationObserver | null} */
      __publicField(this, "_mutationObserver", null);
      /** @type {ResizeObserver | null} */
      __publicField(this, "_resizeObserver", null);
      /** @type {number | null} */
      __publicField(this, "_rafId", null);
      /**
       * Enable URL change listening to reset and re-evaluate on SPA navigations
       */
      __publicField(this, "listenForUrlChanges", true);
    }
    init() {
      if (window.self !== window.top) {
        return;
      }
      if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", () => this._startObserving(), { once: true });
      } else {
        this._startObserving();
      }
    }
    /**
     * Called when URL changes (SPA navigation).
     */
    urlChanged() {
      this._scheduleEvaluation();
    }
    /**
     * Start observing for changes that could affect scrollbar visibility.
     */
    _startObserving() {
      this._scheduleEvaluation();
      this._setupMutationObserver();
      this._setupResizeObserver();
    }
    /**
     * Set up MutationObserver to watch for style/class/content changes on html and body.
     */
    _setupMutationObserver() {
      if (this._mutationObserver) {
        this._mutationObserver.disconnect();
      }
      this._mutationObserver = new MutationObserver(() => {
        this._scheduleEvaluation();
      });
      if (document.documentElement) {
        this._mutationObserver.observe(document.documentElement, {
          attributes: true,
          attributeFilter: ["style", "class"]
        });
      }
      if (document.body) {
        this._mutationObserver.observe(document.body, {
          attributes: true,
          attributeFilter: ["style", "class"]
        });
      }
    }
    /**
     * Set up ResizeObserver to detect content size changes (images loading, dynamic content).
     */
    _setupResizeObserver() {
      if (this._resizeObserver) {
        this._resizeObserver.disconnect();
      }
      this._resizeObserver = new ResizeObserver(() => {
        this._scheduleEvaluation();
      });
      if (document.documentElement) {
        this._resizeObserver.observe(document.documentElement);
      }
      if (document.body) {
        this._resizeObserver.observe(document.body);
      }
    }
    /**
     * Schedule evaluation using requestAnimationFrame to debounce
     */
    _scheduleEvaluation() {
      if (this._rafId !== null) {
        return;
      }
      this._rafId = requestAnimationFrame(() => {
        this._rafId = null;
        this._evaluateLockState();
      });
    }
    /**
     * Evaluate scrollbar visibility and determine lock state
     */
    _evaluateLockState() {
      const shouldLock = this._detectShouldLock();
      this._notifyIfChanged(shouldLock);
    }
    /**
     * Determine if UI should be locked based on scrollbar visibility or content type.
     * Lock if the `isLockedPage` feature setting is enabled for the current page
     * (configured via privacy-config `conditionalChanges` / `patchSettings`);
     * otherwise lock if the page is a direct image display, or if there is no
     * visible vertical scrollbar AND a locking `overflow-y` value is explicitly
     * set on html or body. The set of locking overflow values is controlled by
     * the `overflowTypes` setting (default: `['hidden', 'clip']`).
     * @returns {boolean}
     */
    _detectShouldLock() {
      try {
        if (this.getFeatureSettingEnabled("isLockedPage")) {
          return true;
        }
        if (this.getFeatureSettingEnabled("lockImagePages", "enabled") && this._isImageDisplayPage()) {
          return true;
        }
        const html2 = document.documentElement;
        const body = document.body;
        if (html2 && this._hasExplicitlyVisibleScrollbar(html2)) {
          return false;
        }
        if (body && this._hasExplicitlyVisibleScrollbar(body)) {
          return false;
        }
        return Boolean(html2 && this._hasLockingOverflowY(html2) || body && this._hasLockingOverflowY(body));
      } catch (e) {
        this.log.warn("Failed to detect scroll state:", e);
        return false;
      }
    }
    /**
     * Get the list of `overflow-y` values that indicate the page is in lock mode
     * (no usable scrollbar). Configurable via the `overflowTypes` feature setting.
     * @returns {string[]}
     */
    _getOverflowTypes() {
      return this.getFeatureSetting("overflowTypes") ?? ["hidden", "clip"];
    }
    /**
     * Detect if the current page is a browser-rendered image display page.
     * When navigating directly to an image URL, the browser renders a minimal page
     * with the document's contentType set to an image MIME type (e.g. image/jpeg).
     * @returns {boolean}
     */
    _isImageDisplayPage() {
      return typeof document.contentType === "string" && document.contentType.startsWith("image/");
    }
    /**
     * Check if an element has a visible vertical scrollbar.
     * A scrollbar is visible when content overflows AND `overflow-y` is not in
     * the configured `overflowTypes` list.
     * @param {Element} el
     * @returns {boolean}
     */
    _hasExplicitlyVisibleScrollbar(el) {
      const overflowY = getComputedStyle(el).overflowY;
      return el.scrollHeight > el.clientHeight && !this._getOverflowTypes().includes(overflowY);
    }
    /**
     * Check if the element's computed `overflow-y` matches a configured locking
     * value (default: `hidden`, `clip`).
     * @param {Element} el
     * @returns {boolean}
     */
    _hasLockingOverflowY(el) {
      return this._getOverflowTypes().includes(getComputedStyle(el).overflowY);
    }
    /**
     * Notify native if lock state changed
     * @param {boolean} locked
     */
    _notifyIfChanged(locked) {
      if (locked === this._currentLockState) {
        return;
      }
      this._currentLockState = locked;
      if (locked) {
        this.addDebugFlag();
      }
      this.messaging.notify("uiLockChanged", { locked });
      if (this.shouldLog) {
        this.log.info("UI lock state changed:", locked);
      }
    }
  };

  // src/features/segment-skip/helpers.js
  function isYouTubeHost(hostname) {
    return ["youtube.com", "youtube-nocookie.com"].some((host) => hostname === host || hostname.endsWith(`.${host}`));
  }
  function isNoCookieOrigin(origin) {
    return /^https:\/\/([\w-]+\.)*youtube-nocookie\.com$/.test(origin);
  }
  function shouldActivate({ hostname, origin, isTop, ancestorOrigins }) {
    if (!isYouTubeHost(hostname)) return false;
    if (isTop) return true;
    return isNoCookieOrigin(origin) && ancestorOrigins.length > 0 && ancestorOrigins.every(isNoCookieOrigin);
  }
  function videoIDFromURL(href) {
    const { hostname, pathname, searchParams } = new URL(href);
    if (!isYouTubeHost(hostname)) return null;
    const id = pathname === "/watch" ? searchParams.get("v") : pathname.match(/^\/(?:shorts|live|embed)\/([^/]+)/)?.[1];
    return id && /^[A-Za-z0-9_-]{11}$/.test(id) ? id : null;
  }
  function segmentPosition({ start, end }, duration) {
    if (!(duration > 0) || start >= duration || end <= start) return null;
    return {
      left: `${Math.max(0, start) / duration * 100}%`,
      right: `${(1 - Math.min(end, duration) / duration) * 100}%`
    };
  }
  function segmentAt(segments, time) {
    return segments.find(({ start, end }) => time >= start && time < end) ?? null;
  }
  function matchesDuration({ videoDuration }, duration) {
    return !videoDuration || Math.abs(videoDuration - duration) <= 2;
  }
  function validSelectors(setting, defaults) {
    if (!Array.isArray(setting)) return defaults;
    return setting.filter((s) => typeof s === "string" && isValidSelector(s));
  }

  // src/features/segment-skip/assets/DuckDuckGo-Color-16.svg
  var DuckDuckGo_Color_16_default = '<svg preserveAspectRatio="none" overflow="visible" style="display: block;" width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg">\n<g id="Icon Left" clip-path="url(#clip0_0_54)">\n<path id="Shape" d="M8 16C12.4183 16 16 12.4183 16 8C16 3.58172 12.4183 0 8 0C3.58172 0 0 3.58172 0 8C0 12.4183 3.58172 16 8 16Z" fill-rule="evenodd" clip-rule="evenodd" fill="#DE5833"/>\n<path id="Shape_2" d="M9.1254 13.9688C9.1254 13.9063 9.14073 13.892 8.94206 13.496C8.41406 12.4387 7.88339 10.948 8.12473 9.98667C8.16873 9.812 7.6274 3.51867 7.24473 3.316C6.8194 3.08934 6.29607 2.72977 5.8174 2.64977C5.57454 2.61091 5.25611 2.62932 5.00718 2.66284C4.96294 2.6688 4.96111 2.74832 5.00339 2.76265C5.16682 2.81802 5.36526 2.91415 5.48221 3.0595C5.50435 3.08702 5.47464 3.13029 5.43935 3.13159C5.32911 3.13568 5.12912 3.18189 4.86526 3.40601C4.83474 3.43193 4.86009 3.48006 4.89937 3.47229C5.46643 3.3601 6.04556 3.41538 6.38686 3.72559C6.409 3.74572 6.39742 3.78184 6.36855 3.78968C3.40677 4.59456 3.99308 7.17096 4.78154 10.3327C5.48385 13.1489 5.74813 14.0566 5.83146 14.3331C5.83953 14.3599 5.85835 14.3811 5.88435 14.3915C6.90388 14.7975 9.1254 14.8155 9.1254 14.125V13.9688Z" fill-rule="evenodd" clip-rule="evenodd" fill="#DDDDDD"/>\n<path id="Shape_3" d="M15 8C15 11.866 11.866 15 8 15C4.13401 15 1 11.866 1 8C1 4.13401 4.13401 1 8 1C11.866 1 15 4.13401 15 8ZM6.02601 13.6677C5.75412 12.7749 5.35321 11.3871 4.95582 9.75814L4.8995 9.52782C4.22146 6.75831 3.66766 4.49627 6.70289 3.78563C6.73064 3.77914 6.74421 3.74596 6.72584 3.72417C6.37759 3.31103 5.72519 3.17562 4.90027 3.4602C4.86643 3.47188 4.83706 3.43776 4.85808 3.40879C5.01984 3.18583 5.33595 3.01439 5.49201 2.93924C5.52427 2.9237 5.52231 2.87647 5.48814 2.86578C5.39552 2.83678 5.24384 2.79384 5.07048 2.76256C3.23828 3.78958 2 5.75018 2 8C2 10.6221 3.68205 12.8514 6.02601 13.6677ZM5.31908 2.63078C6.12593 2.22714 7.03644 2 8 2C11.3137 2 14 4.68629 14 8C14 10.894 11.9512 13.3094 9.22488 13.8749C8.53517 12.2837 7.84711 10.3636 8.54675 10.2548C8.57621 10.2503 8.59486 10.2155 8.58077 10.1892C7.15372 7.52966 8.88278 7.72311 9.75596 7.82081C9.97141 7.84492 10.1348 7.86319 10.1857 7.83134C10.4442 7.66976 10.2835 4.12232 8.03945 3.6404C8.03038 3.63845 8.02204 3.63337 8.01626 3.6261C7.45682 2.92138 6.39035 2.5674 5.31908 2.63078Z" fill-rule="evenodd" clip-rule="evenodd" fill="white"/>\n<path id="Shape_4" d="M10.5353 11.3372C10.3645 11.258 9.70761 11.7291 9.27164 12.0907C9.18052 11.9618 9.00872 11.8681 8.62118 11.9355C8.28199 11.9944 8.09475 12.0762 8.0112 12.2172C7.47585 12.0142 6.5752 11.701 6.35761 12.0035C6.11977 12.3342 6.41705 13.8986 6.73294 14.1017C6.89788 14.2077 7.68677 13.7007 8.09873 13.351C8.1652 13.4446 8.2722 13.4982 8.49219 13.4931C8.82488 13.4854 9.3645 13.408 9.44826 13.2531C9.45334 13.2437 9.45772 13.2325 9.46145 13.2198C9.88489 13.3781 10.6301 13.5456 10.7966 13.5206C11.2305 13.4554 10.7362 11.4302 10.5353 11.3372Z" fill="#269B61"/>\n<g id="Shape_5">\n<path d="M9.31078 12.137C9.32875 12.1691 9.34319 12.2029 9.35547 12.2372C9.41583 12.406 9.51418 12.9431 9.43981 13.0758C9.36544 13.2084 8.88239 13.2725 8.5844 13.2776C8.28641 13.2828 8.21933 13.1738 8.15896 13.005C8.11067 12.8699 8.0869 12.5524 8.08748 12.3706C8.07526 12.1009 8.1738 12.0061 8.62923 11.9324C8.96626 11.8778 9.14445 11.9413 9.24731 12.0498C9.72579 11.6927 10.5241 11.1887 10.602 11.2808C10.9903 11.7401 11.0393 12.8334 10.9553 13.2733C10.9278 13.4171 9.64216 13.1308 9.64216 12.9757C9.64216 12.3318 9.47507 12.1551 9.31078 12.137Z" fill="#269B61"/>\n<path d="M6.49457 11.9359C6.59986 11.7693 7.45375 11.9765 7.92247 12.1851C7.92247 12.1851 7.82616 12.6215 7.9795 13.1356C8.02436 13.286 6.90113 13.9553 6.75452 13.8402C6.58508 13.7071 6.27324 12.2862 6.49457 11.9359Z" fill="#269B61"/>\n</g>\n<path id="Shape_6" d="M6.90861 8.55085C6.9777 8.25042 7.29952 7.68433 8.44874 7.69808C9.02975 7.69566 9.75145 7.69783 10.2299 7.64348C10.9411 7.5627 11.4689 7.39068 11.8207 7.2566C12.3182 7.06681 12.4947 7.10914 12.5566 7.2227C12.6246 7.34747 12.5445 7.56294 12.3707 7.76128C12.0386 8.14014 11.4417 8.43371 10.3875 8.52084C9.33335 8.60797 8.63496 8.32519 8.33432 8.78559C8.20466 8.98415 8.30491 9.45214 9.32438 9.59951C10.702 9.79833 11.8334 9.35995 11.9732 9.62471C12.113 9.88947 11.3077 10.4281 9.92787 10.4394C8.54802 10.4507 7.68615 9.95631 7.38051 9.71056C6.99273 9.39877 6.8192 8.94406 6.90861 8.55085Z" fill-rule="evenodd" clip-rule="evenodd" fill="#FAB341"/>\n<g id="Shape_7" opacity="0.8">\n<path d="M8.66576 5.26578C8.74272 5.13975 8.91339 5.04248 9.1927 5.04248C9.47201 5.04248 9.60341 5.15362 9.69437 5.27756C9.71287 5.30277 9.68484 5.33244 9.65614 5.32003C9.64924 5.31705 9.64224 5.314 9.63514 5.31089C9.53299 5.26628 9.40757 5.2115 9.1927 5.20844C8.96289 5.20518 8.81799 5.26273 8.72673 5.31234C8.69598 5.32905 8.64752 5.29565 8.66576 5.26578Z" fill="#14307E"/>\n<path d="M5.52123 5.42702C5.79244 5.31368 6.00559 5.32833 6.15628 5.36398C6.18801 5.37148 6.21006 5.33734 6.18469 5.31688C6.06773 5.22254 5.80596 5.10542 5.46456 5.23272C5.16002 5.34628 5.01647 5.58223 5.01563 5.73735C5.01543 5.77391 5.09064 5.77701 5.11009 5.74606C5.16265 5.66245 5.25002 5.54036 5.52123 5.42702Z" fill="#14307E"/>\n<path d="M9.42994 6.98988C9.19017 6.98988 8.99569 6.79593 8.99569 6.55722C8.99569 6.31851 9.19017 6.12457 9.42994 6.12457C9.66972 6.12457 9.8642 6.31851 9.8642 6.55722C9.8642 6.79593 9.66972 6.98988 9.42994 6.98988ZM9.73579 6.41389C9.73579 6.35208 9.68517 6.302 9.62336 6.302C9.56155 6.302 9.51147 6.35208 9.51093 6.41389C9.51093 6.4757 9.56155 6.52578 9.62336 6.52578C9.6857 6.52578 9.73579 6.4757 9.73579 6.41389Z" fill-rule="evenodd" clip-rule="evenodd" fill="#14307E"/>\n<path d="M6.5528 6.85665C6.5528 7.13532 6.32635 7.36124 6.04662 7.36124C5.76742 7.36124 5.54044 7.13532 5.54044 6.85665C5.54044 6.57798 5.76742 6.35206 6.04662 6.35206C6.32582 6.35206 6.5528 6.57798 6.5528 6.85665ZM6.40361 6.68934C6.40361 6.61741 6.345 6.5588 6.27254 6.5588C6.20061 6.5588 6.142 6.61688 6.14146 6.68934C6.14146 6.76127 6.20007 6.81989 6.27254 6.81989C6.345 6.81989 6.40361 6.76127 6.40361 6.68934Z" fill-rule="evenodd" clip-rule="evenodd" fill="#14307E"/>\n</g>\n</g>\n<defs>\n<clipPath id="clip0_0_54">\n<rect width="16" height="16" fill="white"/>\n</clipPath>\n</defs>\n</svg>\n';

  // src/features/segment-skip/assets/Skip-Recolorable-16.svg
  var Skip_Recolorable_16_default = '<svg preserveAspectRatio="none" overflow="visible" style="display: block;" width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg">\n<g id="Skip-Recolorable-16" clip-path="url(#clip0_0_43)">\n<path id="Background" d="M8 16C12.4183 16 16 12.4183 16 8C16 3.58172 12.4183 0 8 0C3.58172 0 0 3.58172 0 8C0 12.4183 3.58172 16 8 16Z" fill-rule="evenodd" clip-rule="evenodd" fill="#454443" stroke="#454443"/>\n<g id="Foreground">\n<path d="M12 5C12 4.65482 11.7202 4.375 11.375 4.375C11.0298 4.375 10.75 4.65482 10.75 5V11C10.75 11.3452 11.0298 11.625 11.375 11.625C11.7202 11.625 12 11.3452 12 11V5Z" fill="white"/>\n<path d="M4 5.44492C4 4.53967 5.05965 4.04907 5.74991 4.63475L8.76119 7.18977C9.26131 7.61411 9.26131 8.38577 8.76119 8.81011L5.74991 11.3651C5.05965 11.9508 4 11.4602 4 10.555V5.44492Z" fill="white"/>\n</g>\n</g>\n<defs>\n<clipPath id="clip0_0_43">\n<rect width="16" height="16" fill="white"/>\n</clipPath>\n</defs>\n</svg>\n';

  // src/features/segment-skip/assets/Undo-16.svg
  var Undo_16_default = '<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg">\n<circle cx="8" cy="8" r="8" fill="#454443"/>\n<path d="M6.2 5.6H9a2.6 2.6 0 0 1 0 5.2H5.8" stroke="white" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/>\n<path d="M7.6 4 6 5.6l1.6 1.6" stroke="white" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/>\n</svg>\n';

  // ../build/locales/segment-skip-locales.js
  var segment_skip_locales_default = `{"bg":{"segment-skip.json":{"skipButton":"\u041F\u0440\u043E\u043F\u0443\u0441\u043D\u0438","undoSkipButton":"\u041E\u0442\u043C\u0435\u043D\u0438 \u043F\u0440\u043E\u043F\u0443\u0441\u043A\u0430\u043D\u0435\u0442\u043E"}},"cs":{"segment-skip.json":{"skipButton":"P\u0159esko\u010Dit","undoSkipButton":"Vr\xE1tit p\u0159esko\u010Den\xED"}},"da":{"segment-skip.json":{"skipButton":"Spring over","undoSkipButton":"Fortryd Spring over"}},"de":{"segment-skip.json":{"skipButton":"\xDCberspringen","undoSkipButton":"\xDCberspringen r\xFCckg\xE4ngig"}},"el":{"segment-skip.json":{"skipButton":"\u03A0\u03B1\u03C1\u03AC\u03BB\u03B5\u03B9\u03C8\u03B7","undoSkipButton":"\u0391\u03BD\u03B1\u03AF\u03C1\u03B5\u03C3\u03B7 \u03C0\u03B1\u03C1\u03AC\u03BB\u03B5\u03B9\u03C8\u03B7\u03C2"}},"en":{"segment-skip.json":{"skipButton":"Skip","undoSkipButton":"Undo Skip"}},"es":{"segment-skip.json":{"skipButton":"Omitir","undoSkipButton":"Deshacer omisi\xF3n"}},"et":{"segment-skip.json":{"skipButton":"J\xE4ta vahele","undoSkipButton":"T\xFChista vahelej\xE4tmine"}},"fi":{"segment-skip.json":{"skipButton":"Ohita","undoSkipButton":"Kumoa ohitus"}},"fr":{"segment-skip.json":{"skipButton":"Ignorer","undoSkipButton":"Annuler le saut"}},"hr":{"segment-skip.json":{"skipButton":"Presko\u010Di","undoSkipButton":"Poni\u0161ti preskakanje"}},"hu":{"segment-skip.json":{"skipButton":"Kihagy\xE1s","undoSkipButton":"\xC1tugr\xE1s visszavon\xE1sa"}},"it":{"segment-skip.json":{"skipButton":"Salta","undoSkipButton":"Annulla salto"}},"lt":{"segment-skip.json":{"skipButton":"Praleisti","undoSkipButton":"At\u0161aukti praleidim\u0105"}},"lv":{"segment-skip.json":{"skipButton":"Izlaist","undoSkipButton":"Atsaukt izlai\u0161anu"}},"nb":{"segment-skip.json":{"skipButton":"Hopp over","undoSkipButton":"Angre hopp over"}},"nl":{"segment-skip.json":{"skipButton":"Overslaan","undoSkipButton":"Overslaan ongedaan maken"}},"pl":{"segment-skip.json":{"skipButton":"Pomi\u0144","undoSkipButton":"Cofnij pomini\u0119cie"}},"pt":{"segment-skip.json":{"skipButton":"Ignorar","undoSkipButton":"Anular salto"}},"ro":{"segment-skip.json":{"skipButton":"Ignorare","undoSkipButton":"Anuleaz\u0103 omiterea"}},"ru":{"segment-skip.json":{"skipButton":"\u041F\u0440\u043E\u043F\u0443\u0441\u0442\u0438\u0442\u044C","undoSkipButton":"\u041E\u0442\u043C\u0435\u043D\u0438\u0442\u044C \u043F\u0440\u043E\u043F\u0443\u0441\u043A"}},"sk":{"segment-skip.json":{"skipButton":"Presko\u010Di\u0165","undoSkipButton":"Zru\u0161i\u0165 presko\u010Denie"}},"sl":{"segment-skip.json":{"skipButton":"Presko\u010Di","undoSkipButton":"Razveljavi preskok"}},"sv":{"segment-skip.json":{"skipButton":"Hoppa \xF6ver","undoSkipButton":"\xC5ngra \xF6verhoppning"}},"tr":{"segment-skip.json":{"skipButton":"Atla","undoSkipButton":"Atlamay\u0131 Geri Al"}}}`;

  // src/features/segment-skip.js
  var STRINGS = JSON.parse(segment_skip_locales_default);
  var STRINGS_FILE = "segment-skip.json";
  var DEFAULT_PROGRESS_BAR_SELECTORS = [
    ".ytp-progress-bar",
    ".ytChapteredProgressBarHost",
    ".YtChapteredProgressBarHost",
    ".ytProgressBarLineHost",
    ".YtProgressBarLineHost",
    ".YtmProgressBarProgressBarLine"
  ];
  var DESKTOP_PLAYER_SELECTORS = ["#movie_player", ".html5-video-player"];
  var DESKTOP_PLAYER_SELECTOR = `:is(${DESKTOP_PLAYER_SELECTORS.join(", ")})`;
  var DEFAULT_SKIP_BUTTON_HOST_SELECTORS = ["#player-container-id", "#player-controls", ...DESKTOP_PLAYER_SELECTORS];
  var DEFAULT_AD_SHOWING_SELECTORS = [".ad-showing"];
  var DEFAULT_CONTROLS_VISIBLE_SELECTORS = ["#player-control-overlay.fadein"];
  var DEFAULT_CONTROLS_TOGGLE_SELECTORS = ["button#player-controls-a11y-toggle"];
  var DEFAULT_DESKTOP_CONTROLS_VISIBLE_SELECTORS = [":not(.ytp-autohide):not(.ytp-hide-controls)"];
  var SKIP_BUTTON_TIMEOUT_MS = 8e3;
  var UNDO_TIMEOUT_MS = 5e3;
  var SLIDE_OUT_MS = 450;
  var COLLAPSE_FADE_AT_MS = 620;
  var COLLAPSE_DONE_MS = 840;
  var OVERLAY_CLASS = "ddg-segmentskip-overlay";
  var SKIP_BUTTON_CLASS = "ddg-segmentskip-skip";
  var DESKTOP_SIZE_CLASS = "desktop-size";
  var DESKTOP_PLATFORMS = ["macos", "windows"];
  var MOBILE_SKIP_BUTTON_BOTTOM = 16;
  var MOBILE_SKIP_BUTTON_RIGHT = 12;
  var DESKTOP_SKIP_BUTTON_BOTTOM = 145;
  var DESKTOP_SKIP_BUTTON_RIGHT = 20;
  var BUSY_ATTR = "data-ddg-segmentskip-busy";
  var STYLES = `
/* Duck Player's in-player "Watch in Duck Player" icon sits where the skip button does; keep it out of the way. */
[${BUSY_ATTR}] .ddg-overlay[data-size^="video-player"] { display: none !important; }
.${OVERLAY_CLASS} { position: absolute; inset: 0; pointer-events: none; z-index: 1; }
.${OVERLAY_CLASS} > div { position: absolute; top: 0; bottom: 0; min-width: 2px; background: #FAB341; }
/* Mobile: the playhead dot is a sibling of the bar host with no z-index of its own; keep it above the overlay. */
.ytProgressBarPlayheadHost, .YtProgressBarPlayheadHost { z-index: 2; }
/* Desktop: above the played line, below the scrubber knob. The bar is thin until hovered; follow its grow animation. */
.ytp-progress-bar > .${OVERLAY_CLASS} { z-index: 42; transform: scaleY(0.6); transition: transform .1s cubic-bezier(0, 0, 0.2, 1); }
.ytp-progress-bar-container:hover .${OVERLAY_CLASS} { transform: none; }
/* Skip button host: bottom-right over the video, above the progress bar, like YouTube's own "Skip ad" button. The
   button itself lives in the host's closed shadow root, so only its placement is styled from here. */
.${SKIP_BUTTON_CLASS} { position: absolute; right: 12px; bottom: 72px; z-index: 1000; pointer-events: auto; }
#player-container-id > .${SKIP_BUTTON_CLASS} { right: ${MOBILE_SKIP_BUTTON_RIGHT}px; bottom: ${MOBILE_SKIP_BUTTON_BOTTOM}px; }
/* Sized by input, not by site: 48px for touch, 36px with a mouse. */
.${SKIP_BUTTON_CLASS} { --ddg-segmentskip-padding: 16px 14px; }
.${SKIP_BUTTON_CLASS}.${DESKTOP_SIZE_CLASS} {
    --ddg-segmentskip-padding: 10px 12px;
    --ddg-segmentskip-gap: 6px;
    --ddg-segmentskip-font-size: 13px;
}
${DESKTOP_PLAYER_SELECTOR} > .${SKIP_BUTTON_CLASS} { right: ${DESKTOP_SKIP_BUTTON_RIGHT}px; bottom: ${DESKTOP_SKIP_BUTTON_BOTTOM}px; }
/* Embed (Duck Player): fallback until updateSkip places the button from the video's corner. */
#player-controls > .${SKIP_BUTTON_CLASS} { right: 24px; bottom: 140px; }
`;
  var SKIP_BUTTON_STYLES = `
/* Hidden until .on: off the right edge. Removing .on plays the same transition back. The host moves, not the button,
   so the hit area moves with what the user sees. */
:host {
    transform: translateX(calc(100% + 24px)); opacity: 0;
    transition: transform .45s cubic-bezier(.2, 1.1, .3, 1), opacity .2s ease;
}
:host(.on) { transform: none; opacity: 1; }
/* Exit after a tap, phase 2 (.out): fade and shrink. Phase 1 (.collapse) is on the button below. */
:host(.collapse.out) {
    opacity: 0; transform: scale(.85);
    transition: opacity .2s ease, transform .2s ease;
}
button {
    all: unset; box-sizing: border-box; position: relative; display: flex; align-items: center;
    gap: var(--ddg-segmentskip-gap, 8px); padding: var(--ddg-segmentskip-padding, 12px 20px);
    border-radius: 999px; background: #242323; color: #fff;
    font: 700 var(--ddg-segmentskip-font-size, 16px)/16px Roboto, Arial, sans-serif;
    white-space: nowrap; cursor: pointer; box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08), 0 4px 16px rgba(0, 0, 0, 0.08);
    transition: gap .32s cubic-bezier(.4, 0, .2, 1), padding .32s cubic-bezier(.4, 0, .2, 1), transform .1s;
}
button:active { transform: scale(.96); }
button:focus-visible { outline: 2px solid #fff; outline-offset: 2px; }
:host(:not(.on)) button, :host(.collapse) button { pointer-events: none; }
img { display: block; width: 16px; height: 16px; }
/* After an automatic skip (.undo) the button offers to go back, with the undo icon in place of the skip icon. */
.undo-icon, :host(.undo) .skip-icon { display: none; }
:host(.undo) .undo-icon { display: block; }
.collapsible { overflow: hidden; transition: max-width .32s cubic-bezier(.4, 0, .2, 1), opacity .18s ease; }
/* Exit after a tap, phase 1: the logo and label fold away, so the button shrinks towards its right edge. */
:host(.collapse) button { gap: 0; padding-left: 12px; padding-right: 12px; }
:host(.collapse) .collapsible { opacity: 0; }
/* A light that runs once around the edge after the slide in: a turning conic gradient, masked to a 1px ring. A custom
   property can't animate the gradient's angle here, since @property is ignored in a shadow root. */
.sweep {
    position: absolute; inset: -1px; padding: 1px; border-radius: inherit; overflow: hidden; pointer-events: none; opacity: 0;
    -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0); -webkit-mask-composite: xor;
    mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0); mask-composite: exclude;
}
.sweep::before {
    content: ''; position: absolute; left: 50%; top: 50%; width: 120%; aspect-ratio: 1; transform: translate(-50%, -50%);
    background: conic-gradient(transparent 0deg, transparent 250deg, rgba(255, 255, 255, .55) 310deg, transparent 350deg);
}
:host(.on) .sweep { animation: sweep-fade 1.8s cubic-bezier(.45, 0, .25, 1) .35s both; }
:host(.on) .sweep::before { animation: sweep-turn 1.8s cubic-bezier(.45, 0, .25, 1) .35s both; }
@keyframes sweep-fade { 0%, 100% { opacity: 0; } 20%, 80% { opacity: 1; } }
@keyframes sweep-turn { to { transform: translate(-50%, -50%) rotate(360deg); } }
/* The collapse snaps and the sweep is off; the slide and the fade still run. */
@media (prefers-reduced-motion: reduce) {
    button, .collapsible { transition: none; }
    .sweep { display: none; }
}
`;
  var DAX_ICON_URI = `data:image/svg+xml;utf8,${encodeURIComponent(DuckDuckGo_Color_16_default)}`;
  var SKIP_ICON_URI = `data:image/svg+xml;utf8,${encodeURIComponent(Skip_Recolorable_16_default)}`;
  var UNDO_ICON_URI = `data:image/svg+xml;utf8,${encodeURIComponent(Undo_16_default)}`;
  function createIcon(doc, src) {
    const img = doc.createElement("img");
    img.src = src;
    img.alt = "";
    return img;
  }
  function findFirstVisible(doc, selectors) {
    for (const selector of selectors) {
      const match = [...doc.querySelectorAll(selector)].find((el) => el.getClientRects().length > 0);
      if (match) return match;
    }
    return null;
  }
  function getMainVideo(doc) {
    const video = doc.querySelector("video.html5-main-video") ?? doc.querySelector("video");
    return video?.tagName === "VIDEO" ? (
      /** @type {HTMLVideoElement} */
      video
    ) : null;
  }
  function duckPlayerEmbedDocument() {
    return new Promise((resolve) => {
      const attach = () => {
        const iframe = document.querySelector('iframe[src*="/embed/"]');
        if (!(iframe instanceof HTMLIFrameElement)) return false;
        const resolveIfLoaded = () => {
          const doc = iframe.contentDocument;
          if (doc && doc.location.pathname.startsWith("/embed/") && doc.readyState !== "loading") resolve(doc);
        };
        iframe.addEventListener("load", resolveIfLoaded);
        resolveIfLoaded();
        return true;
      };
      if (attach()) return;
      const observer = new MutationObserver(() => {
        if (attach()) observer.disconnect();
      });
      observer.observe(document.documentElement, {
        childList: true,
        subtree: true
      });
    });
  }
  var _videoID, _active2, _enabled, _skipMode, _segments, _seekedInto, _undoPlayback, _undoSeekPending, _overlay, _renderedDuration, _skipButton, _skipButtonExit, _skipButtonConcealTimer, _skipSegment, _undoSegment, _undoTimer, _controlsDismissalVideo, _undoMsLeft, _undoCountdownStart, _skipButtonFor, _skipButtonTimedOut, _skipButtonTimer, _skipButtonMsLeft, _skipButtonCountdownStart, _progressBarSelectors, _skipButtonHostSelectors, _adShowingSelectors, _controlsVisibleSelectors, _controlsToggleSelectors, _desktopControlsVisibleSelectors, _controlsObserver, _hostResizeObserver, _controlsObserved, _doc, _locale, _firedErrors, _barMisses, _pendingSkip;
  var SegmentSkip = class extends ContentFeature {
    constructor() {
      super(...arguments);
      /** @type {string | null} */
      __privateAdd(this, _videoID, null);
      __privateAdd(this, _active2, false);
      // Off until native confirms the user opted in; remote config is the outer gate and is applied before init runs.
      __privateAdd(this, _enabled, false);
      /** @type {Config['skipMode']} */
      __privateAdd(this, _skipMode, "manual");
      /** @type {Segment[]} */
      __privateAdd(this, _segments, []);
      /** @type {string | null} uuid of the segment the user seeked into; skipped manually even in auto mode */
      __privateAdd(this, _seekedInto, null);
      /** @type {{ start: number, end: number } | null} interval the user chose to watch after undo */
      __privateAdd(this, _undoPlayback, null);
      __privateAdd(this, _undoSeekPending, false);
      /** @type {HTMLElement | null} */
      __privateAdd(this, _overlay, null);
      __privateAdd(this, _renderedDuration, 0);
      /** @type {SkipButton | null} */
      __privateAdd(this, _skipButton, null);
      /** @type {ReturnType<typeof setTimeout>[] | null} timers of the skip button's running exit animation */
      __privateAdd(this, _skipButtonExit, null);
      /** @type {ReturnType<typeof setTimeout> | undefined} hides the skip button once it has slid away from YouTube's controls */
      __privateAdd(this, _skipButtonConcealTimer);
      /** @type {Segment | null} */
      __privateAdd(this, _skipSegment, null);
      /** @type {{ start: number, end: number } | null} interval skipped automatically, while the button offers to undo it */
      __privateAdd(this, _undoSegment, null);
      /** @type {ReturnType<typeof setTimeout> | undefined} */
      __privateAdd(this, _undoTimer);
      /** @type {HTMLVideoElement | null} */
      __privateAdd(this, _controlsDismissalVideo, null);
      __privateAdd(this, _undoMsLeft, 0);
      __privateAdd(this, _undoCountdownStart, 0);
      /** @type {string | null} uuid of the segment the skip button is showing for */
      __privateAdd(this, _skipButtonFor, null);
      /** @type {string | null} uuid of the segment whose skip button timed out; stays hidden until playback leaves it */
      __privateAdd(this, _skipButtonTimedOut, null);
      /** @type {ReturnType<typeof setTimeout> | undefined} */
      __privateAdd(this, _skipButtonTimer);
      // Playback time left before the skip button hides, and when the running countdown started (null while stopped).
      __privateAdd(this, _skipButtonMsLeft, 0);
      /** @type {number | null} */
      __privateAdd(this, _skipButtonCountdownStart, null);
      __privateAdd(this, _progressBarSelectors, DEFAULT_PROGRESS_BAR_SELECTORS);
      __privateAdd(this, _skipButtonHostSelectors, DEFAULT_SKIP_BUTTON_HOST_SELECTORS);
      __privateAdd(this, _adShowingSelectors, DEFAULT_AD_SHOWING_SELECTORS);
      __privateAdd(this, _controlsVisibleSelectors, DEFAULT_CONTROLS_VISIBLE_SELECTORS);
      __privateAdd(this, _controlsToggleSelectors, DEFAULT_CONTROLS_TOGGLE_SELECTORS);
      __privateAdd(this, _desktopControlsVisibleSelectors, DEFAULT_DESKTOP_CONTROLS_VISIBLE_SELECTORS);
      /** @type {MutationObserver | null} re-checks the skip button when YouTube shows or hides its controls */
      __privateAdd(this, _controlsObserver, null);
      /** @type {ResizeObserver | null} re-places the skip button when its host resizes, e.g. on rotation while paused */
      __privateAdd(this, _hostResizeObserver, null);
      /** @type {Element | null} the element #controlsObserver watches */
      __privateAdd(this, _controlsObserved, null);
      // The document holding the player. On Android Duck Player it is the embed's, since the script runs only in the top frame.
      __privateAdd(this, _doc, document);
      __privateAdd(this, _locale, "en");
      /** @type {Set<ErrorType>} error events already sent for the current video; timeupdate re-detects them many times a second */
      __privateAdd(this, _firedErrors, /* @__PURE__ */ new Set());
      __privateAdd(this, _barMisses, 0);
      /** @type {{ uuid: string, end: number } | null} our last jump out of a segment, until the next check shows where it landed */
      __privateAdd(this, _pendingSkip, null);
    }
    /**
     * Selector list from feature settings, falling back to `defaults` when the key is absent. Remote config is a
     * hot-fix channel, so malformed entries are dropped rather than letting them throw out of querySelectorAll.
     * @param {string} key
     * @param {string[]} defaults
     * @returns {string[]}
     */
    selectorsSetting(key, defaults) {
      return validSelectors(this.getFeatureSetting(key), defaults);
    }
    /**
     * @param {{ locale?: string, language?: string }} [args]
     */
    async init(args) {
      __privateSet(this, _locale, String(args?.locale || args?.language || "en").toLowerCase().split(/[-_]/)[0] || "en");
      const { hostname, origin, ancestorOrigins } = window.location;
      const frame = {
        hostname,
        origin,
        isTop: window.top === window,
        ancestorOrigins: Array.from(ancestorOrigins ?? [])
      };
      if (!shouldActivate(frame)) return;
      if (this.platform.name === "android" && !frame.isTop) return;
      __privateSet(this, _active2, true);
      if (document.readyState === "loading") {
        await new Promise((resolve) => document.addEventListener("DOMContentLoaded", resolve, { once: true }));
      }
      __privateSet(this, _progressBarSelectors, this.selectorsSetting("progressBarSelectors", DEFAULT_PROGRESS_BAR_SELECTORS));
      __privateSet(this, _skipButtonHostSelectors, this.selectorsSetting("skipButtonHostSelectors", DEFAULT_SKIP_BUTTON_HOST_SELECTORS));
      __privateSet(this, _adShowingSelectors, this.selectorsSetting("adShowingSelectors", DEFAULT_AD_SHOWING_SELECTORS));
      __privateSet(this, _controlsVisibleSelectors, this.selectorsSetting("controlsVisibleSelectors", DEFAULT_CONTROLS_VISIBLE_SELECTORS));
      __privateSet(this, _controlsToggleSelectors, this.selectorsSetting("controlsToggleSelectors", DEFAULT_CONTROLS_TOGGLE_SELECTORS));
      __privateSet(this, _desktopControlsVisibleSelectors, this.selectorsSetting(
        "desktopControlsVisibleSelectors",
        DEFAULT_DESKTOP_CONTROLS_VISIBLE_SELECTORS
      ));
      if (this.platform.name === "android" && frame.isTop && isNoCookieOrigin(origin) && !window.location.pathname.startsWith("/embed/")) {
        __privateSet(this, _doc, await duckPlayerEmbedDocument());
        const style = __privateGet(this, _doc).createElement("style");
        style.textContent = STYLES;
        __privateGet(this, _doc).head.append(style);
      } else {
        injectGlobalStyles(STYLES);
      }
      this.subscribe("onConfigChanged", (config) => this.applyConfig(config));
      try {
        this.applyConfig(await this.request("getConfig", {}));
      } catch {
      }
      this.checkVideoID();
      __privateGet(this, _doc).addEventListener("loadstart", () => this.checkVideoID(), true);
      __privateGet(this, _doc).addEventListener("durationchange", () => this.renderOverlay(), true);
      __privateGet(this, _doc).addEventListener(
        "timeupdate",
        () => {
          this.renderOverlay();
          this.updateSkip();
        },
        true
      );
      __privateGet(this, _doc).addEventListener(
        "seeked",
        (event) => {
          __privateSet(this, _undoSeekPending, false);
          if (event.target === __privateGet(this, _controlsDismissalVideo)) {
            const undo = __privateGet(this, _undoSegment);
            __privateSet(this, _controlsDismissalVideo, null);
            requestAnimationFrame(() => {
              if (!undo || __privateGet(this, _undoSegment) !== undo) return;
              this.dismissControls();
              this.updateSkip();
            });
          }
          this.updateSkip();
        },
        true
      );
      for (const type of ["playing", "pause", "waiting"]) __privateGet(this, _doc).addEventListener(type, () => this.updateSkip(), true);
      __privateGet(this, _doc).addEventListener("seeking", () => this.markSeekedInto(), true);
    }
    // A drag or tap into a segment is a choice, so that segment gets the button instead of an auto skip. Our own skip
    // lands past every segment it touches, so it never marks anything.
    markSeekedInto() {
      const video = getMainVideo(__privateGet(this, _doc));
      const undoSeek = __privateGet(this, _undoSeekPending) && video?.currentTime === __privateGet(this, _undoPlayback)?.start;
      __privateSet(this, _undoSeekPending, false);
      if (undoSeek) return;
      const undo = __privateGet(this, _undoSegment);
      if (undo && video?.currentTime !== Math.min(undo.end, video?.duration ?? Infinity)) this.clearUndo();
      __privateSet(this, _undoPlayback, null);
      __privateSet(this, _seekedInto, video ? segmentAt(this.validSegments(video.duration), video.currentTime)?.uuid ?? null : null);
    }
    // Called by the framework on SPA navigations (registered for every site, hence the #active guard).
    urlChanged() {
      if (__privateGet(this, _active2)) this.checkVideoID();
    }
    /**
     * @param {Config} config
     */
    applyConfig({ enabled, skipMode }) {
      __privateSet(this, _skipMode, skipMode);
      if (enabled === __privateGet(this, _enabled)) {
        this.updateSkip();
        return;
      }
      __privateSet(this, _enabled, enabled);
      __privateSet(this, _videoID, null);
      this.checkVideoID();
    }
    checkVideoID() {
      const location2 = __privateGet(this, _doc).location;
      const ownsPlayer = !isNoCookieOrigin(location2.origin) || getMainVideo(__privateGet(this, _doc));
      const videoID = ownsPlayer ? videoIDFromURL(location2.href) : null;
      if (videoID === __privateGet(this, _videoID)) return;
      __privateSet(this, _videoID, videoID);
      __privateGet(this, _firedErrors).clear();
      __privateSet(this, _barMisses, 0);
      __privateSet(this, _pendingSkip, null);
      __privateSet(this, _segments, []);
      __privateSet(this, _undoPlayback, null);
      __privateSet(this, _undoSeekPending, false);
      this.clearUndo();
      this.renderOverlay();
      this.updateSkip();
      if (videoID && __privateGet(this, _enabled)) void this.fetchSegments(videoID);
    }
    /**
     * @param {string} videoID
     */
    async fetchSegments(videoID) {
      try {
        const { segments } = await this.request("getSegments", { videoID });
        if (videoID !== __privateGet(this, _videoID) || !__privateGet(this, _enabled)) return;
        __privateSet(this, _segments, Array.isArray(segments) ? segments : []);
        __privateSet(this, _renderedDuration, 0);
        this.renderOverlay();
        this.updateSkip();
      } catch {
      }
    }
    // Draws the current segments on the progress bar. Cheap when nothing changed, since timeupdate calls it often.
    renderOverlay() {
      if (!__privateGet(this, _segments).length || this.inAd()) {
        __privateGet(this, _overlay)?.remove();
        return;
      }
      const video = getMainVideo(__privateGet(this, _doc));
      const duration = video?.duration ?? NaN;
      if (__privateGet(this, _overlay)?.isConnected && duration === __privateGet(this, _renderedDuration)) return;
      if (!(duration > 0)) return;
      const bar = findFirstVisible(__privateGet(this, _doc), __privateGet(this, _progressBarSelectors));
      if (!bar) {
        if (video && !video.paused && video.readyState >= video.HAVE_FUTURE_DATA && ++__privateWrapper(this, _barMisses)._ >= 8) {
          void this.fireError("segmentHighlightError");
        }
        return;
      }
      __privateSet(this, _barMisses, 0);
      if (!__privateGet(this, _overlay)) {
        __privateSet(this, _overlay, __privateGet(this, _doc).createElement("div"));
        __privateGet(this, _overlay).className = OVERLAY_CLASS;
      }
      if (__privateGet(this, _overlay).parentElement !== bar) bar.prepend(__privateGet(this, _overlay));
      __privateGet(this, _overlay).replaceChildren(
        ...this.validSegments(duration).flatMap((segment) => {
          const position = segmentPosition(segment, duration);
          if (!position) return [];
          const el = __privateGet(this, _doc).createElement("div");
          el.style.left = position.left;
          el.style.right = position.right;
          return [el];
        })
      );
      __privateSet(this, _renderedDuration, duration);
    }
    // While YouTube plays an ad the video element plays the ad, so its time and duration say nothing about the segments.
    inAd() {
      return findFirstVisible(__privateGet(this, _doc), __privateGet(this, _adShowingSelectors)) !== null;
    }
    // YouTube's controls are on screen. The skip button sits where they draw, so it waits for them to fade.
    controlsVisible() {
      return findFirstVisible(__privateGet(this, _doc), __privateGet(this, _controlsVisibleSelectors)) !== null;
    }
    dismissControls() {
      const controls = findFirstVisible(__privateGet(this, _doc), __privateGet(this, _controlsVisibleSelectors));
      const container = controls?.parentElement;
      if (!container) return;
      for (const selector of __privateGet(this, _controlsToggleSelectors)) {
        const toggle = (
          /** @type {HTMLButtonElement | null} */
          container.querySelector(`button:is(${selector})`)
        );
        if (toggle) {
          toggle.click();
          return;
        }
      }
    }
    /**
     * Desktop youtube.com: the player's controls are on screen. The button stays up where it is.
     * @param {Element} player
     */
    desktopControlsVisible(player) {
      return __privateGet(this, _desktopControlsVisibleSelectors).some((selector) => player.matches(selector));
    }
    /**
     * Toggling the controls changes only classes: no media event fires, and a paused video sends no timeupdate. So while
     * the button is mounted, class changes in its host's subtree re-check it. The host contains the controls on every
     * known surface (the player on desktop, its container or controls layer on mobile).
     * @param {Element} host
     */
    observeControls(host) {
      if (__privateGet(this, _controlsObserved) === host) return;
      __privateGet(this, _controlsObserver) ?? __privateSet(this, _controlsObserver, new MutationObserver((records) => {
        if (records.some((record) => record.target !== __privateGet(this, _skipButton)?.host)) this.updateSkip();
      }));
      __privateGet(this, _controlsObserver).disconnect();
      __privateGet(this, _controlsObserver).observe(host, {
        attributes: true,
        attributeFilter: ["class"],
        subtree: true
      });
      __privateGet(this, _hostResizeObserver) ?? __privateSet(this, _hostResizeObserver, new ResizeObserver(() => this.updateSkip()));
      __privateGet(this, _hostResizeObserver).disconnect();
      __privateGet(this, _hostResizeObserver).observe(host);
      __privateSet(this, _controlsObserved, host);
    }
    /**
     * Segments that apply to the video currently loaded in the player.
     * @param {number} duration
     */
    validSegments(duration) {
      return __privateGet(this, _segments).filter((segment) => matchesDuration(segment, duration));
    }
    /**
     * @param {HTMLVideoElement} video
     * @param {Segment} segment
     */
    skipTo(video, segment) {
      const segments = this.validSegments(video.duration);
      let end = segment.end;
      for (let next = segmentAt(segments, end); next; next = segmentAt(segments, end)) end = next.end;
      video.currentTime = end;
      __privateSet(this, _pendingSkip, { uuid: segment.uuid, end });
      this.hideSkipButton();
      return end;
    }
    /**
     * Reports an error to native through webEvents, at most once per type and video. Gated by
     * `webInterferenceDetection.settings.interferenceTypes.segmentSkip`: off unless its state is enabled and the type's
     * `fireDetectionEvents` flag is true.
     * @param {ErrorType} type
     */
    async fireError(type) {
      if (__privateGet(this, _firedErrors).has(type)) return;
      const settings = this.getFeatureSetting("interferenceTypes", "webInterferenceDetection")?.segmentSkip;
      if (!this._isStateEnabled(settings?.state) || settings.fireDetectionEvents?.[type] !== true) return;
      __privateGet(this, _firedErrors).add(type);
      try {
        const result = await this.callFeatureMethod("webEvents", "fireEvent", { type: `segmentSkip_${type}` });
        if (result instanceof CallFeatureMethodError && this.isDebug) {
          this.log.warn("webEvents.fireEvent failed:", result.message);
        }
      } catch {
      }
    }
    /**
     * Offers to undo an automatic skip for a few seconds.
     * @param {{ start: number, end: number }} segment
     */
    offerUndo(segment) {
      this.clearUndo();
      __privateSet(this, _undoSegment, segment);
      __privateSet(this, _undoMsLeft, UNDO_TIMEOUT_MS);
    }
    /** @param {boolean} controlsVisible */
    updateUndoCountdown(controlsVisible) {
      if (!__privateGet(this, _undoSegment)) return;
      if (controlsVisible) {
        if (__privateGet(this, _undoTimer) !== void 0) {
          clearTimeout(__privateGet(this, _undoTimer));
          __privateSet(this, _undoTimer, void 0);
          __privateSet(this, _undoMsLeft, __privateGet(this, _undoMsLeft) - (Date.now() - __privateGet(this, _undoCountdownStart)));
        }
        return;
      }
      if (__privateGet(this, _undoTimer) !== void 0) return;
      __privateSet(this, _undoCountdownStart, Date.now());
      __privateSet(this, _undoTimer, setTimeout(() => {
        this.clearUndo();
        this.updateSkip();
      }, __privateGet(this, _undoMsLeft)));
    }
    clearUndo() {
      clearTimeout(__privateGet(this, _undoTimer));
      __privateSet(this, _undoTimer, void 0);
      __privateSet(this, _undoSegment, null);
      __privateSet(this, _controlsDismissalVideo, null);
    }
    /**
     * Shows the skip button in `parent` as `kind`, sliding it in when it wasn't on screen. Showing it while it animates
     * out turns it back around. On mobile, while YouTube's controls show it slides away and stays mounted but hidden, so
     * its countdown keeps the time already used, and slides in again once they fade. On desktop it stays visible in
     * place; its countdown pauses while they show.
     * @param {Element} parent
     * @param {'skip' | 'undo'} kind
     * @param {boolean} visible
     * @returns {HTMLElement} the button's shadow host
     */
    showSkipButton(parent, kind, visible) {
      __privateGet(this, _skipButton) ?? __privateSet(this, _skipButton, this.createSkipButton());
      const { host, label } = __privateGet(this, _skipButton);
      if (__privateGet(this, _skipButtonExit)) this.resetSkipButton();
      const kindChanged = host.classList.contains("undo") !== (kind === "undo");
      if (kindChanged) {
        host.classList.toggle("undo", kind === "undo");
        label.textContent = this.localized(kind === "undo" ? "undoSkipButton" : "skipButton");
      }
      const moved = host.parentElement !== parent;
      if (moved) {
        host.style.bottom = "";
        host.style.right = "";
        parent.append(host);
      }
      if (!visible) {
        if (host.classList.contains("on")) {
          host.classList.remove("on");
          __privateSet(this, _skipButtonConcealTimer, setTimeout(() => {
            __privateSet(this, _skipButtonConcealTimer, void 0);
            host.style.display = "none";
          }, SLIDE_OUT_MS));
        } else if (__privateGet(this, _skipButtonConcealTimer) === void 0) {
          host.style.display = "none";
        }
        return host;
      }
      clearTimeout(__privateGet(this, _skipButtonConcealTimer));
      __privateSet(this, _skipButtonConcealTimer, void 0);
      const wasHidden = host.style.display === "none";
      host.style.display = "";
      if (moved || kindChanged || wasHidden || !host.classList.contains("on")) {
        host.classList.remove("on");
        void host.offsetWidth;
      }
      host.classList.add("on");
      return host;
    }
    /**
     * Animates the skip button out, then removes it. A tap folds it down to the skip icon; anything else slides it off.
     * @param {'collapse' | 'slide'} exit
     */
    hideSkipButton(exit = "slide") {
      this.stopSkipButtonCountdown();
      __privateSet(this, _skipButtonFor, null);
      __privateGet(this, _controlsObserver)?.disconnect();
      __privateGet(this, _hostResizeObserver)?.disconnect();
      __privateSet(this, _controlsObserved, null);
      if (!__privateGet(this, _skipButton)?.host.isConnected || __privateGet(this, _skipButtonExit)) return;
      const { host, collapsible } = __privateGet(this, _skipButton);
      if (exit === "slide") {
        host.classList.remove("on");
        __privateSet(this, _skipButtonExit, [setTimeout(() => this.removeSkipButton(), SLIDE_OUT_MS)]);
        return;
      }
      for (const el of collapsible) el.style.maxWidth = `${el.offsetWidth}px`;
      void host.offsetWidth;
      host.classList.add("collapse");
      for (const el of collapsible) el.style.maxWidth = "0";
      __privateSet(this, _skipButtonExit, [
        setTimeout(() => host.classList.add("out"), COLLAPSE_FADE_AT_MS),
        setTimeout(() => this.removeSkipButton(), COLLAPSE_DONE_MS)
      ]);
    }
    removeSkipButton() {
      if (!__privateGet(this, _skipButton)) return;
      const { host } = __privateGet(this, _skipButton);
      host.remove();
      this.resetSkipButton();
      host.classList.remove("on");
      host.style.display = "";
    }
    // Cancels any exit animation and clears its state.
    resetSkipButton() {
      if (!__privateGet(this, _skipButton)) return;
      const { host, collapsible } = __privateGet(this, _skipButton);
      for (const timer of __privateGet(this, _skipButtonExit) ?? []) clearTimeout(timer);
      __privateSet(this, _skipButtonExit, null);
      clearTimeout(__privateGet(this, _skipButtonConcealTimer));
      __privateSet(this, _skipButtonConcealTimer, void 0);
      host.classList.remove("collapse", "out");
      for (const el of collapsible) el.style.maxWidth = "";
    }
    startSkipButtonCountdown() {
      const uuid = __privateGet(this, _skipButtonFor);
      if (!uuid || __privateGet(this, _skipButtonCountdownStart) !== null) return;
      __privateSet(this, _skipButtonCountdownStart, Date.now());
      __privateSet(this, _skipButtonTimer, setTimeout(() => {
        __privateSet(this, _skipButtonTimedOut, uuid);
        this.hideSkipButton();
      }, __privateGet(this, _skipButtonMsLeft)));
    }
    stopSkipButtonCountdown() {
      clearTimeout(__privateGet(this, _skipButtonTimer));
      if (__privateGet(this, _skipButtonCountdownStart) === null) return;
      __privateSet(this, _skipButtonMsLeft, __privateGet(this, _skipButtonMsLeft) - (Date.now() - __privateGet(this, _skipButtonCountdownStart)));
      __privateSet(this, _skipButtonCountdownStart, null);
    }
    // Reacts to the playhead: in auto mode seeks past a segment as soon as playback enters it, in manual mode (or for
    // a segment the user seeked into) shows the skip button while inside one and hides it otherwise; while YouTube's
    // controls are on screen the button stays mounted but hidden. An ended video is never inside one: a segment end
    // past the player's duration clamps the skip to the end, still before that end.
    updateSkip() {
      const video = getMainVideo(__privateGet(this, _doc));
      __privateSet(this, _skipSegment, video && !video.ended && __privateGet(this, _segments).length && !this.inAd() ? segmentAt(this.validSegments(video.duration), video.currentTime) : null);
      if (__privateGet(this, _pendingSkip)) {
        const { uuid: uuid2, end } = __privateGet(this, _pendingSkip);
        __privateSet(this, _pendingSkip, null);
        if (video && __privateGet(this, _skipSegment)?.uuid === uuid2 && video.currentTime < Math.min(end, video.duration)) {
          void this.fireError("segmentSkipError");
        }
      }
      if (__privateGet(this, _undoPlayback) && (!video || video.currentTime < __privateGet(this, _undoPlayback).start || video.currentTime >= __privateGet(this, _undoPlayback).end)) {
        __privateSet(this, _undoPlayback, null);
        __privateSet(this, _undoSeekPending, false);
      }
      if (__privateGet(this, _skipSegment)?.uuid !== __privateGet(this, _seekedInto)) __privateSet(this, _seekedInto, null);
      let autoSkipped = false;
      if (video && !video.seeking && __privateGet(this, _skipSegment) && __privateGet(this, _skipMode) === "auto" && !__privateGet(this, _seekedInto) && !__privateGet(this, _undoPlayback)) {
        const end = this.skipTo(video, __privateGet(this, _skipSegment));
        this.offerUndo({ start: __privateGet(this, _skipSegment).start, end });
        __privateSet(this, _skipSegment, null);
        autoSkipped = true;
      }
      const uuid = __privateGet(this, _skipSegment)?.uuid ?? null;
      if (uuid !== __privateGet(this, _skipButtonTimedOut)) __privateSet(this, _skipButtonTimedOut, null);
      if (uuid) this.clearUndo();
      const skippable = uuid && !__privateGet(this, _skipButtonTimedOut) && !__privateGet(this, _undoPlayback);
      const kind = skippable ? "skip" : __privateGet(this, _undoSegment) && !this.inAd() ? "undo" : null;
      __privateGet(this, _doc).documentElement.toggleAttribute(BUSY_ATTR, Boolean(uuid || kind));
      const host = kind ? findFirstVisible(__privateGet(this, _doc), __privateGet(this, _skipButtonHostSelectors)) : null;
      if (kind && !host) void this.fireError("buttonPlacementError");
      if (!host || !kind) {
        this.updateUndoCountdown(false);
        this.hideSkipButton();
        return;
      }
      const desktop = host.matches(DESKTOP_PLAYER_SELECTOR);
      const desktopPlatform = DESKTOP_PLATFORMS.includes(this.platform.name);
      const desktopEmbed = host.id === "player-controls" && (desktopPlatform || this.platform.name === "ios" && !/\bMobile\b/.test(navigator.userAgent));
      const staysVisibleWithControls = desktop || desktopEmbed;
      if (autoSkipped && !staysVisibleWithControls) {
        if (video?.seeking) __privateSet(this, _controlsDismissalVideo, video);
        else this.dismissControls();
      }
      const controlsVisible = desktop ? this.desktopControlsVisible(host) : this.controlsVisible();
      const visible = staysVisibleWithControls || !controlsVisible;
      this.updateUndoCountdown(!visible);
      const skipButton = this.showSkipButton(host, kind, visible);
      skipButton.classList.toggle(DESKTOP_SIZE_CLASS, desktopPlatform);
      if (skippable && __privateGet(this, _skipButtonFor) !== uuid) {
        this.stopSkipButtonCountdown();
        __privateSet(this, _skipButtonFor, uuid);
        __privateSet(this, _skipButtonMsLeft, SKIP_BUTTON_TIMEOUT_MS);
      }
      this.observeControls(host);
      if (skippable && !controlsVisible && video && !video.paused && video.readyState >= video.HAVE_FUTURE_DATA) {
        this.startSkipButtonCountdown();
      } else {
        this.stopSkipButtonCountdown();
      }
      const mobile = host.id === "player-container-id";
      if (!mobile && host.id !== "player-controls") return;
      const hostRect = host.getBoundingClientRect();
      const videoRect = video?.getBoundingClientRect();
      const bottom = desktopEmbed ? DESKTOP_SKIP_BUTTON_BOTTOM : MOBILE_SKIP_BUTTON_BOTTOM;
      const right = desktopEmbed ? DESKTOP_SKIP_BUTTON_RIGHT : MOBILE_SKIP_BUTTON_RIGHT;
      if (videoRect?.height) {
        skipButton.style.bottom = `${Math.max(0, Math.round(hostRect.bottom - videoRect.bottom)) + bottom}px`;
      } else if (mobile) {
        skipButton.style.bottom = "";
      }
      if (videoRect?.height) {
        skipButton.style.right = `${Math.max(0, Math.round(hostRect.right - videoRect.right)) + right}px`;
      } else if (mobile) {
        skipButton.style.right = "";
      }
    }
    /**
     * Localized copy for a key: the bundled locale, then bundled English.
     * @param {string} key
     * @returns {string}
     */
    localized(key) {
      return STRINGS[__privateGet(this, _locale)]?.[STRINGS_FILE]?.[key] ?? STRINGS.en?.[STRINGS_FILE]?.[key] ?? key;
    }
    // A closed shadow root keeps the button's markup and listeners out of reach of YouTube's scripts. Built with DOM
    // calls, not innerHTML: YouTube enforces Trusted Types, which blocks assigning a plain string to innerHTML.
    /** @returns {SkipButton} */
    createSkipButton() {
      const host = __privateGet(this, _doc).createElement("div");
      host.className = SKIP_BUTTON_CLASS;
      const shadow = host.attachShadow({ mode: "closed" });
      const style = __privateGet(this, _doc).createElement("style");
      style.textContent = SKIP_BUTTON_STYLES;
      const button = __privateGet(this, _doc).createElement("button");
      button.type = "button";
      button.setAttribute("aria-live", "polite");
      const logo = createIcon(__privateGet(this, _doc), DAX_ICON_URI);
      const label = __privateGet(this, _doc).createElement("span");
      label.textContent = this.localized("skipButton");
      const sweep = __privateGet(this, _doc).createElement("span");
      sweep.className = "sweep";
      for (const el of [logo, label]) el.className = "collapsible";
      const skipIcon = createIcon(__privateGet(this, _doc), SKIP_ICON_URI);
      skipIcon.className = "skip-icon";
      const undoIcon = createIcon(__privateGet(this, _doc), UNDO_ICON_URI);
      undoIcon.className = "undo-icon";
      button.append(logo, label, skipIcon, undoIcon, sweep);
      shadow.append(style, button);
      button.addEventListener("pointerdown", (e) => e.stopPropagation());
      button.addEventListener("click", (e) => {
        e.stopPropagation();
        const video = getMainVideo(__privateGet(this, _doc));
        const undo = __privateGet(this, _undoSegment);
        if (video && undo) {
          this.clearUndo();
          this.hideSkipButton();
          __privateSet(this, _undoPlayback, undo);
          __privateSet(this, _undoSeekPending, true);
          video.currentTime = undo.start;
          return;
        }
        if (!video || !__privateGet(this, _skipSegment)) return;
        this.hideSkipButton("collapse");
        this.skipTo(video, __privateGet(this, _skipSegment));
      });
      return { host, label, collapsible: [logo, label] };
    }
  };
  _videoID = new WeakMap();
  _active2 = new WeakMap();
  _enabled = new WeakMap();
  _skipMode = new WeakMap();
  _segments = new WeakMap();
  _seekedInto = new WeakMap();
  _undoPlayback = new WeakMap();
  _undoSeekPending = new WeakMap();
  _overlay = new WeakMap();
  _renderedDuration = new WeakMap();
  _skipButton = new WeakMap();
  _skipButtonExit = new WeakMap();
  _skipButtonConcealTimer = new WeakMap();
  _skipSegment = new WeakMap();
  _undoSegment = new WeakMap();
  _undoTimer = new WeakMap();
  _controlsDismissalVideo = new WeakMap();
  _undoMsLeft = new WeakMap();
  _undoCountdownStart = new WeakMap();
  _skipButtonFor = new WeakMap();
  _skipButtonTimedOut = new WeakMap();
  _skipButtonTimer = new WeakMap();
  _skipButtonMsLeft = new WeakMap();
  _skipButtonCountdownStart = new WeakMap();
  _progressBarSelectors = new WeakMap();
  _skipButtonHostSelectors = new WeakMap();
  _adShowingSelectors = new WeakMap();
  _controlsVisibleSelectors = new WeakMap();
  _controlsToggleSelectors = new WeakMap();
  _desktopControlsVisibleSelectors = new WeakMap();
  _controlsObserver = new WeakMap();
  _hostResizeObserver = new WeakMap();
  _controlsObserved = new WeakMap();
  _doc = new WeakMap();
  _locale = new WeakMap();
  _firedErrors = new WeakMap();
  _barMisses = new WeakMap();
  _pendingSkip = new WeakMap();
  var segment_skip_default = SegmentSkip;

  // ddg:platformFeatures:ddg:platformFeatures
  var ddg_platformFeatures_default = {
    ddg_feature_webDetection: WebDetection,
    ddg_feature_fingerprintingAudio: FingerprintingAudio,
    ddg_feature_fingerprintingBattery: FingerprintingBattery,
    ddg_feature_fingerprintingCanvas: FingerprintingCanvas,
    ddg_feature_googleRejected: GoogleRejected,
    ddg_feature_gpc: GlobalPrivacyControl,
    ddg_feature_fingerprintingHardware: FingerprintingHardware,
    ddg_feature_referrer: Referrer,
    ddg_feature_fingerprintingScreenSize: FingerprintingScreenSize,
    ddg_feature_fingerprintingTemporaryStorage: FingerprintingTemporaryStorage,
    ddg_feature_navigatorInterface: NavigatorInterface,
    ddg_feature_elementHiding: ElementHiding,
    ddg_feature_exceptionHandler: ExceptionHandler,
    ddg_feature_apiManipulation: ApiManipulation,
    ddg_feature_webCompat: web_compat_default,
    ddg_feature_webEvents: web_events_default,
    ddg_feature_webInterferenceDetection: WebInterferenceDetection,
    ddg_feature_detectorPerf: DetectorPerf,
    ddg_feature_breakageReporting: BreakageReporting,
    ddg_feature_duckPlayer: DuckPlayerFeature,
    ddg_feature_messageBridge: message_bridge_default,
    ddg_feature_pageContext: PageContext,
    ddg_feature_browserUiLock: BrowserUiLock,
    ddg_feature_segmentSkip: segment_skip_default
  };

  // src/url-change.js
  var urlChangeListeners = /* @__PURE__ */ new Set();
  function registerForURLChanges(listener) {
    if (urlChangeListeners.size === 0) {
      listenForURLChanges();
    }
    urlChangeListeners.add(listener);
  }
  function handleURLChange(navigationType = "unknown") {
    for (const listener of urlChangeListeners) {
      listener(navigationType);
    }
  }
  function listenForURLChanges() {
    const urlChangedInstance = new ContentFeature(
      "urlChanged",
      {},
      {},
      /** @type {any} */
      {}
    );
    const nav = (
      /** @type {any} */
      globalThis.navigation
    );
    if (nav && "addEventListener" in nav) {
      const navigations = /* @__PURE__ */ new WeakMap();
      nav.addEventListener("navigate", (event) => {
        navigations.set(event.target, event.navigationType);
      });
      nav.addEventListener("navigatesuccess", (event) => {
        const navigationType = navigations.get(event.target);
        handleURLChange(navigationType);
        navigations.delete(event.target);
      });
      return;
    }
    if (isBeingFramed()) {
      return;
    }
    const historyMethodProxy = new DDGProxy(urlChangedInstance, History.prototype, "pushState", {
      apply(target, thisArg, args) {
        const changeResult = DDGReflect.apply(target, thisArg, args);
        handleURLChange("push");
        return changeResult;
      }
    });
    historyMethodProxy.overload();
    const historyMethodProxyReplace = new DDGProxy(urlChangedInstance, History.prototype, "replaceState", {
      apply(target, thisArg, args) {
        const changeResult = DDGReflect.apply(target, thisArg, args);
        handleURLChange("replace");
        return changeResult;
      }
    });
    historyMethodProxyReplace.overload();
    window.addEventListener("popstate", () => {
      handleURLChange("traverse");
    });
  }

  // src/content-scope-features.js
  var initArgs = null;
  var updates = [];
  var _features2 = {};
  var alwaysInitFeatures = /* @__PURE__ */ new Set(["cookie"]);
  var performanceMonitor = new PerformanceMonitor();
  var isHTMLDocument = document instanceof HTMLDocument || document instanceof XMLDocument && document.createElement("div") instanceof HTMLDivElement;
  var isSVGDocument = document instanceof XMLDocument && document.contentType === "image/svg+xml" && document.documentElement?.localName === "svg" && document.documentElement.namespaceURI === "http://www.w3.org/2000/svg";
  var svgFeatures = /* @__PURE__ */ new Set(["sitePermissionsGeolocation", "sitePermissionsMediaCapture", "sitePermissionsGeolocationPolicy"]);
  function load(args) {
    const mark = performanceMonitor.mark("load");
    if (!isHTMLDocument && !isSVGDocument) {
      return;
    }
    const importConfig = {
      trackerLookup: void 0,
      injectName: "android",
      contentScopeScriptsVersion: "26.0.0"
    };
    const bundledFeatureNames = typeof importConfig.injectName === "string" ? platformSupport[importConfig.injectName] ?? [] : [];
    const featuresToLoad = isGloballyDisabled(args) ? platformSpecificFeatures : args.site.enabledFeatures || bundledFeatureNames;
    for (const featureName of bundledFeatureNames) {
      if (!isHTMLDocument && !svgFeatures.has(featureName)) {
        continue;
      }
      if (featuresToLoad.includes(featureName)) {
        const ContentFeature2 = ddg_platformFeatures_default["ddg_feature_" + featureName];
        if (!ContentFeature2) {
          if (args.debug) {
            console.error("Missing feature constructor for", featureName);
          }
          continue;
        }
        const featureInstance2 = new ContentFeature2(featureName, importConfig, _features2, args);
        if (!featureInstance2.getFeatureSettingEnabled("additionalCheck", "enabled")) {
          continue;
        }
        if (!featureInstance2.callLoad()) {
          continue;
        }
        _features2[featureName] = featureInstance2;
      }
    }
    mark.end();
  }
  async function getFeatures() {
    await Promise.all(Object.entries(_features2));
    return _features2;
  }
  async function init(args) {
    const mark = performanceMonitor.mark("init");
    initArgs = args;
    if (!isHTMLDocument && !isSVGDocument) {
      return;
    }
    if (args.messageSecret) {
      registerMessageSecret(args.messageSecret);
    }
    initStringExemptionLists(args);
    const features = await getFeatures();
    await Promise.allSettled(
      Object.entries(features).map(async ([featureName, featureInstance2]) => {
        if (!isFeatureBroken(args, featureName) || alwaysInitExtensionFeatures(args, featureName)) {
          if (!featureInstance2.getFeatureSettingEnabled("additionalCheck", "enabled")) {
            featureInstance2.markFeatureAsSkipped("additionalCheck disabled");
            return;
          }
          await featureInstance2.callInit(args);
          const hasUrlChangedMethod = "urlChanged" in featureInstance2 && typeof featureInstance2.urlChanged === "function";
          if (featureInstance2.listenForUrlChanges || hasUrlChangedMethod) {
            registerForURLChanges((navigationType) => {
              featureInstance2.recomputeSiteObject();
              if (hasUrlChangedMethod) {
                featureInstance2.urlChanged(navigationType);
              }
            });
          }
        } else {
          featureInstance2.markFeatureAsSkipped("feature is broken or disabled on this site");
        }
      })
    );
    while (updates.length) {
      const update = updates.pop();
      await updateFeaturesInner(update);
    }
    mark.end();
    if (args.debug) {
      performanceMonitor.measureAll();
    }
  }
  function alwaysInitExtensionFeatures(args, featureName) {
    return args.platform.name === "extension" && alwaysInitFeatures.has(featureName);
  }
  async function updateFeaturesInner(args) {
    const features = await getFeatures();
    Object.entries(features).forEach(([featureName, featureInstance2]) => {
      if (initArgs && !isFeatureBroken(initArgs, featureName) && featureInstance2.listenForUpdateChanges) {
        featureInstance2.update(args);
      }
    });
  }

  // entry-points/android.js
  function initCode() {
    const config = $CONTENT_SCOPE$;
    const userUnprotectedDomains = $USER_UNPROTECTED_DOMAINS$;
    const userPreferences = $USER_PREFERENCES$;
    const isPageTranslation = false;
    const processedConfig = processConfig(
      config,
      userUnprotectedDomains,
      userPreferences,
      isPageTranslation ? platformSpecificFeatures : []
    );
    const configConstruct = processedConfig;
    const messageCallback = configConstruct.messageCallback;
    const messageSecret2 = configConstruct.messageSecret;
    const javascriptInterface = configConstruct.javascriptInterface;
    processedConfig.messagingConfig = new AndroidMessagingConfig({
      messageSecret: messageSecret2,
      messageCallback,
      javascriptInterface,
      target: globalThis,
      debug: processedConfig.debug
    });
    load(getLoadArgs(processedConfig));
    init(processedConfig);
  }
  initCode();
})();
