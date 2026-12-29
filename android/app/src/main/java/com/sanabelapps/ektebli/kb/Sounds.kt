package com.sanabelapps.ektebli.kb

/**
 * Finds words by how they sound, across alphabets: "3amel eh" is عامل إيه, and ميتنج is "meeting".
 * [rules]: letters as typed -> how the word may spell them, and how unlikely that is; ^ and $ are the word's ends.
 * [silent]: letters of the word that people leave out.
 */
class Sounds private constructor(private val words: Words, private val rules: Map<String, List<Pair<String, Float>>>, private val silent: List<Pair<String, Float>>, private val most: Float) {
    class Hit(val word: String, val weight: Float, val cost: Float) { val score get() = weight - 2.2f * cost }

    fun search(typed: String, count: Int = 3): List<Hit> {
        val t = typed.lowercase().replace('’', '\'')
        if (t.length !in 2..20) return emptyList()
        val best = HashMap<String, Hit>()
        val seen = HashMap<String, Float>()
        var steps = 0

        fun go(at: Int, prefix: String, lo: Int, hi: Int, cost: Float) {
            if (cost > most || lo >= hi || ++steps > 30_000) return
            val state = "$at $prefix"
            if ((seen[state] ?: Float.MAX_VALUE) <= cost) return
            seen[state] = cost
            if (at == t.length) {
                var i = lo
                while (i < hi && words.key(i) == prefix) {
                    val w = words.word(i)
                    if (words.weight(i) > 0f && (best[w]?.cost ?: Float.MAX_VALUE) > cost) best[w] = Hit(w, words.weight(i), cost)
                    i++
                }
                return
            }
            fun on(next: Int, out: String, more: Float) {
                if (out.isEmpty()) return go(next, prefix, lo, hi, cost + more)
                val p = prefix + out
                val a = words.from(p, lo, hi)
                go(next, p, a, words.from(p + '\uffff', a, hi), cost + more)
            }
            for (n in minOf(3, t.length - at) downTo 1) {
                val chunk = t.substring(at, at + n)
                val ends = at + n == t.length
                val found = (if (at == 0) rules["^$chunk"] else null) ?: (if (ends) rules["$chunk$"] else null) ?: rules[chunk]
                found?.forEach { (out, more) -> on(at + n, out, more) }
                // a doubled letter is one letter, stressed
                if (n == 2 && chunk[0] == chunk[1] && found == null) rules["${chunk[0]}"]?.forEach { (out, more) -> on(at + 2, out, more) }
            }
            if (at > 0) for ((out, more) in silent) on(at, out, more)
        }
        go(0, "", 0, words.size, 0f)
        return best.values.sortedByDescending { it.score }.take(count)
    }

    companion object {
        /** "b=ب t=ت,ط.3": the number after a spelling is its cost; "-" is nothing. */
        private fun table(s: String) = s.trim().split(Regex("\\s+")).associate { r ->
            r.substringBefore('=') to r.substringAfter('=').split(',').map { o -> one(o) }
        }
        private fun one(o: String): Pair<String, Float> {
            val out = o.takeWhile { it != '.' }
            return (if (out == "-") "" else out) to (if (out.length == o.length) 0f else ("0" + o.substring(out.length)).toFloat())
        }

        /** Arabic written in Latin letters and digits, the Egyptian way. Spellings are folded, as in [fold]. */
        private val FRANCO = table("""
            ^a=ا,ع.8 ^e=ا,اي.1,ع.8 ^i=ا,اي ^o=ا,او.1 ^u=ا,او.1 ^el=ال,ال.1 ^al=ال ^il=ال ^l=ل,ال.35
            a=ا,-.27,ع.9 a$=ه,ا,ي.25,اء.3,-.3 ah$=ه,اه.2 an$=ان,ا.15,ن.1 aa=ا e=-,ي.12,ا.5 e$=ي.1,ه.25,-.3 eh$=يه,ه.25 i=ي,-.1 i$=ي o=و,-.05 o$=و,ه.15,وا.1 u=و,-.1 u$=و,وا.1
            ou=و oo=و ee=ي ei=ي ai=ي,اي.1 ay=ي,اي.1 ey=ي y=ي w=و aw=و,او.1 ow=و
            2=ا,ء,ق,ي.3,و.3,-.4 ^2=ا,ق a2=ا,ق,اق,اء,-.4 3=ع 3'=غ 4=ش.2,ذ.3 5=خ 6=ط 6'=ظ 7=ح 7'=خ 8=ق,غ.2 9=ص,ق.2 9'=ض
            b=ب p=ب t=ت,ط.3 th=ث,ذ.2,ته.3 g=ج,غ.7,ق.7 j=ج h=ه,ح.5 kh=خ d=د,ض.3,ذ.4 dh=ذ,ض.2,ظ.2 z=ز,ذ.2,ظ.3 r=ر s=س,ص.25,ث.5
            sh=ش ch=ش.1,تش.1 gh=غ f=ف v=ف q=ق k=ك,ق.5 l=ل m=م n=ن x=كس '=-,ع.3
        """)
        private val FRANCO_SILENT = listOf("ا" to 0.45f, "ي" to 0.55f, "و" to 0.6f)

        /** English words written in Arabic letters. */
        private val LOAN = table("""
            ^ا=a,e.05,i.05,o.05,u.05 ^اي=i,e,ea,ei.1 ^او=o,ou,u.1,au,aw ا=a,o.1,u.1,e.5,-.4 اي=i,ai,ay,y.1 و=o,u,w,ou,oo,ow,au.1,oa,oe.1 ي=i,e,y,ee,ea,ai,ie,ay,ei.1,a.1 يو=u,ew,eu ي$=y,ie,ey,i,ee,ay
            ب=b,p ت=t,tt,ed.2 ط=t.1 ث=th ج=g,j,dg.1,gg غ=g,gh ح=h.4 خ=ch.4,kh د=d,dd ذ=th ر=r,rr ز=z,s,se.05,zz س=s,ss,c.1,ce.05,sc.1 ش=sh,ch.1,ti.05,ssi.1,ci.1 تش=ch,tch
            ص=s.2 ض=d.3 ظ=z.3 ع=-.6,a.6 ف=f,v,ff,ph,gh.3 ق=c.2,k.2,q ك=c,k,ck,cc,ch.2 كس=x,cks,ks ل=l,ll م=m,mm ن=n,nn,kn.2,gn.1 نج=ng ه=h,wh.1 ه$=a.1,e.2,ah
        """)
        private val LOAN_SILENT = listOf("a", "e", "i", "o", "u").map { it to 0.16f } + ("r" to 0.5f)

        fun franco(arabic: Words) = Sounds(arabic, FRANCO, FRANCO_SILENT, 1.6f)
        fun loans(english: Words) = Sounds(english, LOAN, LOAN_SILENT, 0.9f)
    }
}
