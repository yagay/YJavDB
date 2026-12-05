package com.yagay.yjavdb

import java.util.Locale

/** A single canonical key for both hexadecimal and Base32 BitTorrent v1 identities. */
object Btih {
    fun normalize(identity:String):String?{
        val raw=identity.removePrefix("urn:btih:").uppercase(Locale.ROOT)
        if(raw.matches(Regex("[0-9A-F]{40}")))return raw.lowercase(Locale.ROOT)
        if(!raw.matches(Regex("[A-Z2-7]{32}")))return null
        val alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var bits=0
        var buffer=0
        val bytes=ArrayList<Int>(20)
        for(ch in raw){
            buffer=(buffer shl 5) or alphabet.indexOf(ch)
            bits+=5
            if(bits>=8){
                bits-=8
                bytes.add((buffer shr bits) and 255)
                buffer=buffer and ((1 shl bits)-1)
            }
        }
        return bytes.joinToString(""){"%02x".format(Locale.ROOT,it)}
    }
}
