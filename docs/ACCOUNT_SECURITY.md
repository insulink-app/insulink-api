# Account security

How the api protects an account, and the error codes the app and the panel
switch on.

## Guarding endpoints

`AppAuthenticationFilter` guards every handler method carrying `@AppEndpoint`.
Whether a request is guarded is decided by asking Spring's own
`RequestMappingHandlerMapping` (`EndpointRepository.routesToAnnotated`), not by
comparing the URI: the old string comparison let `/v1/glucose/%68istory/`
reach the controller unguarded. A request the mapping cannot resolve on a known
path counts as guarded (fail closed).

A token only passes while the session it names is `ACTIVE` and belongs to the
same user, so a logout or a password change ends it at once rather than when
the 10 minute token runs out. Status codes stay as the clients expect them:
417 = refresh and retry, 403 = the session is over. `/logout/` is guarded like
the rest, so a logout with an expired token answers 417 and goes through after
the client's refresh.

## Sessions and refresh tokens

- Refresh tokens live 90 days; every refresh hands out a new one.
- Only a SHA-256 digest is stored. Rows from before that still hold the token
  itself and are accepted until their next rotation.
- The token the current one replaced stays good for one more rotation, and so
  does any token issued up to 5 minutes before the current one. A burst of
  refreshes (lost responses retried, the app and its service refreshing at
  once) hands out several tokens within seconds, and concurrent saves of the
  session row drop some of them; refusing those logged users out. An older,
  properly signed token coming back closes the session: it is a stolen copy or
  one already traded in. Tokens issued before the `iat` claim was added only
  get the one-rotation rule.
- A token also stays good as long as nothing newer was redeemed: the session
  remembers the issue date of the newest token it redeemed
  (`redeemed_issued_at`), and any token issued since then is accepted. On a
  weak connection the app retries with the token it holds while every answer
  gets lost, and each attempt rotates; two lost answers in a row used to close
  the session and sign the user out. Only once the app redeems a newer token
  does an older one count as stolen.
- A session lookup that fails (database busy or down) answers 503, not 403, so
  the app retries instead of signing out.
- A password change closes every other session of the account.

## Signing in

`SignInThrottle` refuses sign-ins (1003) after 5 failures for one account name
or 20 from one client address within 15 minutes. An attempt is counted before
its password is verified and taken back when the password is right, so
attempts sent at the same time cannot all pass. The password asked again
inside a session (password change, key change, deletion) goes through the same
throttle (`PasswordConfirmation`): it counts on the account name, so it shares
the sign-in limit, and on the account id, which a rename does not reset. It is
in memory: a restart resets it. nginx adds a per-address rate limit on `/v1/signin/`, `/v1/signup/`
and `/v1/refresh/` for both hosts (`proxy/default.conf`). An unknown name
costs one hash check like a wrong password, so timing does not reveal which
names exist.

Passwords are hashed with Argon2id. Hashes from before that switch are Argon2i
and keep verifying (`Hashing` picks the variant off the stored hash); they are
not rewritten.

New passwords (sign-up, password change) need at least
`User.MINIMUM_PASSWORD_LENGTH` (10) characters; older, shorter ones still sign
in.

## The wrapped data key

`/user/key/find/` returns, `/user/key/change/` stores the user's data key,
wrapped on the device with a key derived from the password. The api treats it
as an opaque JSON object of at most 4 KB (the format is the app's, see its
`docs/POD_KEY_ENCRYPTION.md`). Storing needs the password, so a stolen session
cannot swap in its own key. `/user/password/change/` takes the key re-wrapped
for the new password in the same request, so key and password never disagree.

## Deleting an account

`/user/delete/` (password required) deletes the user and every row in every
table with a `user_id` column, in one transaction (`AccountEraser`). Tables are
found through `information_schema`, so new tables are covered without touching
the eraser. The predictor removes the model file of a user that no longer
exists on its next daily run.

## Error codes

| Code | Endpoint | Meaning |
|---|---|---|
| 1000 | sign-in | wrong name or password |
| 1003 | sign-in | too many failed attempts, try later |
| 1005 | sign-up, password change | new password shorter than 10 characters |
| 1000 | password change, key change, delete | wrong current password |
| 1003 | password change, key change, delete | too many wrong passwords, try later |
| 1000 | name change | blank name or more than 100 characters |
| 1007 | name change | another account has that name |
| 1000 | language change | not a language the clients offer (`de`, `en`) |
| 1001 | password change, key change | `key` is not a JSON object of at most 4 KB |
| 1006 | password change | the account holds a wrapped key and the request brings no re-wrapped one |
| 1000 | key find | the account has no key yet |
| 1603 | meal estimate | the day's 30 kept estimates or 60 attempts are used up |

## Request size

A list a sync or report endpoint takes has a ceiling far above what the app
sends (`ApiRequestBody.getObjectList(key, maximum)`). A longer list answers 413
and stores nothing. It is refused instead of cut short because a replace-all
sync would otherwise drop the entries past the cut.

## Signing keys

At startup `SigningKeyAudit` logs an error when `web.authentication_key` or
`web.refresh_key` is shorter than 32 bytes or both are the same key. It does
not stop the start.
