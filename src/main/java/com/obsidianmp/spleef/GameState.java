package com.obsidianmp.spleef;

/**
 * Etats possibles d'une arene Spleef.
 */
public enum GameState {
    /** L'arene attend des joueurs. */
    WAITING,
    /** Le nombre minimum de joueurs est atteint, compte a rebours en cours. */
    COUNTDOWN,
    /** La partie est en cours. */
    PLAYING,
    /** La partie se termine (annonce du gagnant, nettoyage). */
    ENDING
}
