package cn.kasuminova.astd.renderer.effect.system

import cn.kasuminova.astd.api.AstdLog
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.WeaponAPI
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

internal object WeaponSpriteHider {

    private const val MOD_STATIC = 0x0008
    private const val MOD_FINAL = 0x0010

    private val log = AstdLog.logger

    private val warnedSites: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    private val classLoader: ClassLoader? = Class::class.java.classLoader
    private val fieldClass: Class<*> = Class.forName("java.lang.reflect.Field", false, classLoader)
    private val methodClass: Class<*> = Class.forName("java.lang.reflect.Method", false, classLoader)
    private val fieldArrayClass: Class<*> = Class.forName("[Ljava.lang.reflect.Field;", false, classLoader)
    private val methodArrayClass: Class<*> = Class.forName("[Ljava.lang.reflect.Method;", false, classLoader)

    private val lookup: MethodHandles.Lookup = MethodHandles.lookup()

    private val getDeclaredFieldsHandle: MethodHandle = lookup
        .findVirtual(Class::class.java, "getDeclaredFields", MethodType.methodType(fieldArrayClass))
        .asType(MethodType.methodType(Array<Any>::class.java, Class::class.java))
    private val getDeclaredMethodsHandle: MethodHandle = lookup
        .findVirtual(Class::class.java, "getDeclaredMethods", MethodType.methodType(methodArrayClass))
        .asType(MethodType.methodType(Array<Any>::class.java, Class::class.java))

    private val getFieldHandle: MethodHandle = lookup
        .findVirtual(fieldClass, "get", MethodType.methodType(Any::class.java, Any::class.java))
        .asType(MethodType.methodType(Any::class.java, Any::class.java, Any::class.java))
    private val setFieldHandle: MethodHandle = lookup
        .findVirtual(fieldClass, "set", MethodType.methodType(Void.TYPE, Any::class.java, Any::class.java))
        .asType(MethodType.methodType(Void.TYPE, Any::class.java, Any::class.java, Any::class.java))
    private val setFieldAccessibleHandle: MethodHandle = lookup
        .findVirtual(fieldClass, "setAccessible", MethodType.methodType(Void.TYPE, Boolean::class.javaPrimitiveType))
        .asType(MethodType.methodType(Void.TYPE, Any::class.java, Boolean::class.javaPrimitiveType))
    private val getFieldNameHandle: MethodHandle = lookup
        .findVirtual(fieldClass, "getName", MethodType.methodType(String::class.java))
        .asType(MethodType.methodType(String::class.java, Any::class.java))
    private val getFieldTypeHandle: MethodHandle = lookup
        .findVirtual(fieldClass, "getType", MethodType.methodType(Class::class.java))
        .asType(MethodType.methodType(Class::class.java, Any::class.java))
    private val getFieldModifiersHandle: MethodHandle = lookup
        .findVirtual(fieldClass, "getModifiers", MethodType.methodType(Int::class.javaPrimitiveType))
        .asType(MethodType.methodType(Int::class.javaPrimitiveType, Any::class.java))

    private val getMethodNameHandle: MethodHandle = lookup
        .findVirtual(methodClass, "getName", MethodType.methodType(String::class.java))
        .asType(MethodType.methodType(String::class.java, Any::class.java))
    private val getMethodParamCountHandle: MethodHandle = lookup
        .findVirtual(methodClass, "getParameterCount", MethodType.methodType(Int::class.javaPrimitiveType))
        .asType(MethodType.methodType(Int::class.javaPrimitiveType, Any::class.java))
    private val setMethodAccessibleHandle: MethodHandle = lookup
        .findVirtual(methodClass, "setAccessible", MethodType.methodType(Void.TYPE, Boolean::class.javaPrimitiveType))
        .asType(MethodType.methodType(Void.TYPE, Any::class.java, Boolean::class.javaPrimitiveType))
    private val invokeMethodHandle: MethodHandle = lookup
        .findVirtual(
            methodClass,
            "invoke",
            MethodType.methodType(Any::class.java, Any::class.java, Array<Any>::class.java),
        )
        .asType(MethodType.methodType(Any::class.java, Any::class.java, Any::class.java, Array<Any>::class.java))

    private class FieldSlot(val name: String, val rawField: Any)

    private class WeaponSpriteBinding(
        val candidates: List<FieldSlot>,
        val barrelField: FieldSlot?,
        val underField: FieldSlot?,
        val triedDistinctHints: Boolean,
    )

    private sealed class UnwrapStrategy {
        data class ByMethod(val rawMethod: Any) : UnwrapStrategy()
        data class ByField(val rawField: Any) : UnwrapStrategy()
        object Unavailable : UnwrapStrategy()
    }

    private val unwrapCache = ConcurrentHashMap<Class<*>, UnwrapStrategy>()
    private val bindingCache = ConcurrentHashMap<Class<*>, WeaponSpriteBinding>()

    @Volatile
    private var cachedEmptySprite: Any? = null

    fun hideBarrelSprite(weapon: WeaponAPI): Boolean {
        val empty = resolveEmptySprite() ?: return false
        val barrelHint = weapon.sprite?.let(::unwrapUnderlyingSprite)
        val underHint = weapon.underSpriteAPI?.let(::unwrapUnderlyingSprite)
        return hideBarrelOnTarget(weapon, empty, barrelHint, underHint)
    }

    fun hideAllSprites(weapon: WeaponAPI): Boolean {
        val empty = resolveEmptySprite() ?: return false
        val barrelHint = weapon.sprite?.let(::unwrapUnderlyingSprite)
        val underHint = weapon.underSpriteAPI?.let(::unwrapUnderlyingSprite)
        return hideAllOnTarget(weapon, empty, barrelHint, underHint)
    }

    internal fun hideBarrelOnTarget(
        target: Any,
        emptySprite: Any,
        barrelHint: Any? = null,
        underHint: Any? = null,
    ): Boolean {
        val binding = resolveBinding(target, emptySprite.javaClass, barrelHint, underHint)
        val barrel = binding.barrelField
        if (barrel == null) {
            warnOnce("barrel:${target.javaClass.name}", "未定位到 ${target.javaClass.name} 的 barrelSprite 字段，跳过 UI 隐藏")
            return false
        }
        return replaceFieldIfDifferent(target, barrel, emptySprite)
    }

    internal fun hideAllOnTarget(
        target: Any,
        emptySprite: Any,
        barrelHint: Any? = null,
        underHint: Any? = null,
    ): Boolean {
        val binding = resolveBinding(target, emptySprite.javaClass, barrelHint, underHint)
        var matchedAny = false
        binding.barrelField?.let {
            if (replaceFieldIfDifferent(target, it, emptySprite)) matchedAny = true
        }
        binding.underField?.let {
            if (replaceFieldIfDifferent(target, it, emptySprite)) matchedAny = true
        }
        if (barrelHint != null || underHint != null) {
            for (slot in binding.candidates) {
                if (slot === binding.barrelField || slot === binding.underField) continue
                val current = readField(slot.rawField, target) ?: continue
                if (current === emptySprite) {
                    matchedAny = true
                } else if (current === barrelHint || current === underHint) {
                    if (replaceFieldIfDifferent(target, slot, emptySprite)) matchedAny = true
                }
            }
        }
        if (!matchedAny) {
            warnOnce("all:${target.javaClass.name}", "未定位到 ${target.javaClass.name} 的任何底层精灵字段，无法隐藏原版绘制")
        }
        return matchedAny
    }

    internal fun unwrapUnderlyingSprite(wrapper: Any): Any? {
        val strategy = unwrapCache.computeIfAbsent(wrapper.javaClass) { cls ->
            discoverUnwrapStrategy(cls, wrapper)
        }
        return try {
            when (strategy) {
                is UnwrapStrategy.ByMethod -> invokeMethodHandle.invokeExact(strategy.rawMethod, wrapper, emptyArray<Any>())
                is UnwrapStrategy.ByField -> getFieldHandle.invokeExact(strategy.rawField, wrapper)
                UnwrapStrategy.Unavailable -> null
            }
        } catch (t: Throwable) {
            warnOnce("unwrap:${wrapper.javaClass.name}", "解包 ${wrapper.javaClass.name} 底层精灵失败", t)
            null
        }
    }

    internal fun clearCachesForTest() {
        unwrapCache.clear()
        bindingCache.clear()
    }

    private fun resolveEmptySprite(): Any? {
        cachedEmptySprite?.let { return it }
        val api = try {
            Global.getSettings().getSprite("misc", "empty")
        } catch (t: Throwable) {
            warnOnce("empty.api", "读取原版空精灵 misc/empty 失败", t)
            null
        } ?: run {
            warnOnce("empty.null", "原版空精灵 misc/empty 返回 null")
            return null
        }
        val underlying = unwrapUnderlyingSprite(api)
        if (underlying == null) {
            warnOnce("empty.unwrap", "无法从 ${api.javaClass.name} 解包空底层 Sprite")
            return null
        }
        cachedEmptySprite = underlying
        return underlying
    }

    private fun discoverUnwrapStrategy(wrapperClass: Class<*>, sample: Any): UnwrapStrategy {
        // 优先命中原版 SpriteAPI 实现类公开/包内 getSprite() 方法。
        var cls: Class<*>? = wrapperClass
        while (cls != null && cls != Any::class.java) {
            val methods = getDeclaredMethodsHandle.invokeExact(cls) as Array<Any>
            for (method in methods) {
                val name = getMethodNameHandle.invokeExact(method) as String
                val params = getMethodParamCountHandle.invokeExact(method) as Int
                if (name == "getSprite" && params == 0) {
                    setMethodAccessibleHandle.invokeExact(method, true)
                    return UnwrapStrategy.ByMethod(method)
                }
            }
            cls = cls.superclass
        }

        // 版本改名/混淆回退：按字段类型特征启发式定位唯一底层 Sprite 对象。
        var fallbackCandidate: Any? = null
        var fallbackCount = 0
        cls = wrapperClass
        while (cls != null && cls != Any::class.java) {
            val fields = getDeclaredFieldsHandle.invokeExact(cls) as Array<Any>
            for (field in fields) {
                val mods = getFieldModifiersHandle.invokeExact(field) as Int
                if ((mods and MOD_STATIC) != 0) continue
                val type = getFieldTypeHandle.invokeExact(field) as Class<*>
                if (type.isPrimitive || type == wrapperClass) continue
                setFieldAccessibleHandle.invokeExact(field, true)
                val value = getFieldHandle.invokeExact(field, sample) ?: continue
                if (type.simpleName.contains("Sprite", ignoreCase = true) && !type.isInterface) {
                    return UnwrapStrategy.ByField(field)
                }
                val pkg = type.name
                if (!pkg.startsWith("java.") && !pkg.startsWith("kotlin.")) {
                    fallbackCandidate = field
                    fallbackCount++
                }
            }
            cls = cls.superclass
        }
        if (fallbackCount == 1 && fallbackCandidate != null) {
            return UnwrapStrategy.ByField(fallbackCandidate)
        }
        return UnwrapStrategy.Unavailable
    }

    private fun resolveBinding(
        target: Any,
        spriteClass: Class<*>,
        barrelHint: Any?,
        underHint: Any?,
    ): WeaponSpriteBinding {
        val distinctHints = barrelHint !== underHint && (barrelHint != null || underHint != null)
        val existing = bindingCache[target.javaClass]
        if (existing != null) {
            val complete = existing.barrelField != null && existing.underField != null
            if (complete || existing.triedDistinctHints || !distinctHints) {
                return existing
            }
        }

        val candidates = existing?.candidates ?: collectSpriteFieldCandidates(target.javaClass, spriteClass)
        var barrel: FieldSlot? = existing?.barrelField ?: candidates.firstOrNull { it.name == "barrelSprite" }
        var under: FieldSlot? = existing?.underField ?: candidates.firstOrNull { it.name == "underSprite" }

        if (barrel == null) {
            val namedBarrel = candidates.filter { slot ->
                val lower = slot.name.lowercase()
                (lower.contains("barrel") || lower.contains("turret")) &&
                    !lower.contains("under") && !lower.contains("glow") && !lower.contains("recoil")
            }
            if (namedBarrel.size == 1) barrel = namedBarrel[0]
        }
        if (under == null) {
            val namedUnder = candidates.filter { slot ->
                val lower = slot.name.lowercase()
                lower.contains("under") && !lower.contains("glow")
            }
            if (namedUnder.size == 1) under = namedUnder[0]
        }

        // 若字段名已混淆，结合运行时引用身份匹配区分 barrel 与 under。
        if ((barrel == null || under == null) && distinctHints) {
            for (slot in candidates) {
                val value = readField(slot.rawField, target) ?: continue
                if (barrel == null && barrelHint != null && value === barrelHint) {
                    barrel = slot
                } else if (under == null && underHint != null && value === underHint) {
                    under = slot
                }
            }
        }

        // 二元排除：仅存在两个同类型精灵字段且已识别一方时，补全另一方。
        if (candidates.size == 2) {
            if (barrel == null && under != null) {
                barrel = candidates.first { it !== under }
            } else if (under == null && barrel != null) {
                under = candidates.first { it !== barrel }
            }
        }

        val binding = WeaponSpriteBinding(
            candidates = candidates,
            barrelField = barrel,
            underField = under,
            triedDistinctHints = distinctHints || (existing?.triedDistinctHints == true),
        )
        bindingCache[target.javaClass] = binding
        return binding
    }

    private fun collectSpriteFieldCandidates(targetClass: Class<*>, spriteClass: Class<*>): List<FieldSlot> {
        val result = ArrayList<FieldSlot>()
        var cls: Class<*>? = targetClass
        while (cls != null && cls != Any::class.java) {
            val fields = getDeclaredFieldsHandle.invokeExact(cls) as Array<Any>
            for (field in fields) {
                val mods = getFieldModifiersHandle.invokeExact(field) as Int
                if ((mods and (MOD_STATIC or MOD_FINAL)) != 0) continue
                val type = getFieldTypeHandle.invokeExact(field) as Class<*>
                if (type == Any::class.java || type.isInterface || type.isPrimitive) continue
                if (!type.isAssignableFrom(spriteClass)) continue
                setFieldAccessibleHandle.invokeExact(field, true)
                val name = getFieldNameHandle.invokeExact(field) as String
                result += FieldSlot(name, field)
            }
            cls = cls.superclass
        }
        return result
    }

    private fun readField(rawField: Any, target: Any): Any? =
        try {
            getFieldHandle.invokeExact(rawField, target)
        } catch (t: Throwable) {
            warnOnce("read:${target.javaClass.name}", "读取 ${target.javaClass.name} 精灵字段失败", t)
            null
        }

    private fun replaceFieldIfDifferent(target: Any, slot: FieldSlot, emptySprite: Any): Boolean =
        try {
            val current = getFieldHandle.invokeExact(slot.rawField, target)
            if (current !== emptySprite) {
                setFieldHandle.invokeExact(slot.rawField, target, emptySprite)
            }
            true
        } catch (t: Throwable) {
            warnOnce("set:${target.javaClass.name}.${slot.name}", "替换 ${target.javaClass.name}.${slot.name} 为空精灵失败", t)
            false
        }

    private fun warnOnce(key: String, message: String, t: Throwable? = null) {
        if (!warnedSites.add(key)) return
        if (t != null) {
            log.warn("[ASTD] WeaponSpriteHider: $message", t)
        } else {
            log.warn("[ASTD] WeaponSpriteHider: $message")
        }
    }
}
