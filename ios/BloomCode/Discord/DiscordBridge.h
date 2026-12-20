#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// Thin Objective-C wrapper over the Discord Social SDK (C++). All policy (what to show, privacy, throttling)
/// lives in Swift (`DiscordPresence`). Every callback runs on the main thread, from `-runCallbacks`.
@interface DiscordBridge : NSObject

+ (instancetype)shared;

/// Creates the SDK client. Returns NO if the SDK could not start.
- (BOOL)setupWithApplicationId:(uint64_t)applicationId;

/// Opens the Discord authorization page (PKCE) and exchanges the code. Completion: access, refresh, expiresIn, error.
- (void)signInWithCompletion:(void (^)(NSString *_Nullable access, NSString *_Nullable refresh, NSInteger expiresIn, NSString *_Nullable error))completion;

/// Exchanges a stored refresh token for a new access token.
- (void)refreshWithToken:(NSString *)refreshToken completion:(void (^)(NSString *_Nullable access, NSString *_Nullable refresh, NSInteger expiresIn, NSString *_Nullable error))completion;

/// Looks up the signed-in user's name (also proves the token is valid).
- (void)fetchUserWithToken:(NSString *)accessToken completion:(void (^)(NSString *_Nullable name, NSString *_Nullable error))completion;

/// UpdateToken + Connect. Status changes arrive through `statusHandler`.
- (void)connectWithToken:(NSString *)accessToken completion:(void (^)(NSString *_Nullable error))completion;

- (void)disconnect;

/// 0 disconnected, 1 connecting, 2 connected, 3 ready, 4 reconnecting, 5 disconnecting, 6 http wait.
@property (nonatomic, readonly) NSInteger status;
@property (nonatomic, copy, nullable) void (^statusHandler)(NSInteger status, NSString *_Nullable error);

- (void)updateWithDetails:(NSString *)details
                    state:(NSString *)state
               largeImage:(NSString *)largeImage
                largeText:(NSString *)largeText
               smallImage:(NSString *)smallImage
                smallText:(NSString *)smallText
              startMillis:(int64_t)startMillis
               completion:(void (^_Nullable)(NSString *_Nullable error))completion;

- (void)clearPresence;

/// Pumps SDK callbacks. Call ~10 times a second on the main thread while the SDK is in use.
- (void)runCallbacks;

@end

NS_ASSUME_NONNULL_END
