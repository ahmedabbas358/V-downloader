Pod::Spec.new do |s|
  s.name             = 'vdl_ios_native'
  s.version          = '1.0.0'
  s.summary          = 'Native StoreKit 2, Keychain, AVFoundation and Photos bridge for V-Media Pro iOS.'
  s.description      = 'Provides Apple StoreKit 2 billing, Security Keychain storage, Photos library saving, and AVAssetExportSession lossless media trimming.'
  s.homepage         = 'https://github.com/ahmedabbas358/V-downloader'
  s.license          = { :type => 'GPL-3.0' }
  s.author           = { 'V-Media Pro' => 'support@vdownloader.app' }
  s.source           = { :path => '.' }
  s.source_files     = 'Classes/**/*.swift'
  s.dependency 'Flutter'
  s.platform         = :ios, '15.0'
  s.frameworks       = 'StoreKit', 'Security', 'AVFoundation', 'Photos', 'UIKit'
  s.swift_version    = '5.9'

  s.pod_target_xcconfig = { 'DEFINES_MODULE' => 'YES', 'EXCLUDED_ARCHS[sdk=iphonesimulator*]' => 'i386' }
end
