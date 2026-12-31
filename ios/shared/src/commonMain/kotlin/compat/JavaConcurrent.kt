package java.util.concurrent

/** Used only as a cache from the interface thread here; a real port needs a lock or an actor. */
class ConcurrentHashMap<K, V> : MutableMap<K, V> by HashMap()
