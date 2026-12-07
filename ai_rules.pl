% Checks a few properties of the planner's rules by brute force (the rule space is small).
%
%   java AIRulesExport > ai_actions.pl      (redo this after changing an action or goal)
%   swipl -q -g main -t halt ai_rules.pl
%
% Runtime checks like "a token is free" are treated as unknown, so every action counts as possibly valid.

:- consult(ai_actions).

sensed(F) :- fact(F), \+ goal_only(F).

% ---------------------------------------------------------------------------------------------------
% Property 1: an attack on the player is never possible without an attack token.
% Any action that brings the player down or pins them must require has_token.

attack_effect(target_down).
attack_effect(player_pinned).

attack_without_token(A) :-
    action(A), eff_set(A, E), attack_effect(E), \+ pre_true(A, has_token).

% Property 2: a token is only ever taken by an enemy that sees the player.
token_without_sight(A) :-
    action(A), eff_set(A, has_token), \+ pre_true(A, player_visible).

% ---------------------------------------------------------------------------------------------------
% Property 3: every goal has a plan of at most 4 actions from some state the sensors can produce.
%
% Backward search (regression). A requirement is a pair True-False of fact sets. Regressing through an
% action A: A must set at least one required-true fact, must not clear a required-true fact or set a
% required-false one; the new requirement adds A's preconditions. A requirement is a possible start
% state when it needs no goal-only fact to be true and no fact both true and false.

regress(True-False, A, True1-False1) :-
    action(A),
    findall(F, eff_set(A, F), Set), findall(F, eff_clear(A, F), Clear),
    findall(F, pre_true(A, F), PT), findall(F, pre_false(A, F), PF),
    list_to_ord_set(Set, S), list_to_ord_set(Clear, C),
    ord_intersect(S, True),                       % relevant: achieves something needed
    \+ ord_intersect(C, True),                    % doesn't undo something needed
    \+ ord_intersect(S, False),                   % doesn't make true something that must be false
    ord_subtract(True, S, T0), list_to_ord_set(PT, PTs), ord_union(T0, PTs, True1),
    ord_subtract(False, C, F0), list_to_ord_set(PF, PFs), ord_union(F0, PFs, False1),
    \+ ord_intersect(True1, False1).

start_state(True-_) :- forall(member(F, True), sensed(F)).

% plan(+Requirement, +MaxSteps, -Plan, -StartRequirement)
plan(Req, _, [], Req) :- start_state(Req).
plan(Req, Max, Plan, Start) :-
    Max > 0, M1 is Max - 1,
    regress(Req, A, Req1),
    plan(Req1, M1, Rest, Start),
    append(Rest, [A], Plan).

% At least one step when the goal wants anything (a goal already true at the start needs no plan).
shortest_plan(G, Plan, Start) :-
    findall(F, goal_wants(G, F), Wants), list_to_ord_set(Wants, W),
    ( W == [] -> Min = 0 ; Min = 1 ),
    between(Min, 4, N), length(Plan, N),
    plan(W-[], N, Plan, Start), !.

dead_goal(G) :- goal(G), \+ shortest_plan(G, _, _).

% Property 4: every action is part of some goal's plan (no action the planner can never use).
used_action(A) :-
    goal(G), findall(F, goal_wants(G, F), Wants), list_to_ord_set(Wants, W),
    between(1, 4, N), length(Plan, N), plan(W-[], N, Plan, _), memberchk(A, Plan).
dead_action(A) :- action(A), \+ used_action(A).

% ---------------------------------------------------------------------------------------------------

report(Name, Goal, Witness) :-
    findall(Witness, Goal, Bad),
    (   Bad == []
    ->  format("PASS  ~w~n", [Name])
    ;   format("FAIL  ~w: ~w~n", [Name, Bad])
    ).

main :-
    report('attacks need a token (shoot_player, suppress_fire)', attack_without_token(A), A),
    report('a token is only taken while seeing the player', token_without_sight(A2), A2),
    report('every goal has a plan of 4 steps or fewer', dead_goal(G), G),
    report('every action appears in some plan', dead_action(A3), A3),
    format("~nShortest plan per goal, with the facts it needs at the start (the justification):~n"),
    forall(goal(G2),
           (   shortest_plan(G2, P, T-F)
           ->  format("  ~w: ~w~n      needs true ~w, false ~w~n", [G2, P, T, F])
           ;   format("  ~w: no plan~n", [G2])
           )).
